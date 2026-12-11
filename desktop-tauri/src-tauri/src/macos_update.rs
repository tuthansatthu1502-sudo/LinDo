use std::ffi::CString;
use std::fs;
use std::io;
use std::os::unix::ffi::OsStrExt;
use std::path::Path;

pub(crate) const BACKUP_ENV: &str = "LINDO_UPDATED_FROM_STAGE";
const PREFIX: &str = ".lindo-update-";

pub(crate) fn staging_dir(parent: &Path) -> io::Result<tempfile::TempDir> {
    tempfile::Builder::new()
        .prefix(PREFIX)
        .rand_bytes(16)
        .tempdir_in(parent)
}

fn swap_bundles(left: &Path, right: &Path) -> io::Result<()> {
    let left = CString::new(left.as_os_str().as_bytes())?;
    let right = CString::new(right.as_os_str().as_bytes())?;
    // Both C strings remain valid for this call. RENAME_SWAP leaves both paths
    // intact if the filesystem cannot atomically exchange the two bundles.
    if unsafe { libc::renamex_np(left.as_ptr(), right.as_ptr(), libc::RENAME_SWAP) } == 0 {
        Ok(())
    } else {
        Err(io::Error::last_os_error())
    }
}

pub(crate) fn replace_and_restart(
    stage: tempfile::TempDir,
    target: &Path,
    restart: impl FnOnce() -> io::Error,
) -> String {
    let staged = stage.path().join("Lindo.app");
    if let Err(error) = swap_bundles(&staged, target) {
        crate::bridge::record_native_diag_ring(
            "ERROR",
            "SYSTEM",
            "Updater",
            "macOS 原子替换应用包失败，原版本已保留",
            Some(&format!("target={} err={error}", target.display())),
        );
        return format!("无法替换应用，原版本已保留：{error}");
    }
    let error = restart(); // A successful exec never returns.
    if let Err(rollback) = swap_bundles(&staged, target) {
        let backup = stage.keep().join("Lindo.app");
        crate::bridge::record_native_diag_ring(
            "ERROR",
            "SYSTEM",
            "Updater",
            "macOS 更新启动失败且回滚旧版失败",
            Some(&format!(
                "exec_err={error} rollback_err={rollback} backup={}",
                backup.display()
            )),
        );
        return format!(
            "启动新版失败：{error}。恢复旧版失败：{rollback}。旧版保存在 {}",
            backup.display()
        );
    }
    crate::bridge::record_native_diag_ring(
        "WARN",
        "SYSTEM",
        "Updater",
        "macOS 新版启动失败，已自动回滚至原版本",
        Some(&format!("exec_err={error}")),
    );
    format!("新版未能启动，已恢复原版本：{error}")
}

pub(crate) fn cleanup_previous_bundle(target: &Path) {
    let Some(name) = std::env::var_os(BACKUP_ENV) else {
        return;
    };
    let Some(suffix) = name.to_str().and_then(|s| s.strip_prefix(PREFIX)) else {
        return;
    };
    if suffix.len() != 16 || !suffix.bytes().all(|b| b.is_ascii_alphanumeric()) {
        return;
    }
    let Some(parent) = target.parent() else {
        return;
    };
    let stage = parent.join(name);
    if !fs::symlink_metadata(&stage).is_ok_and(|meta| meta.is_dir()) {
        return;
    }
    if fs::remove_dir_all(stage.join("Lindo.app")).is_ok() {
        let _ = fs::remove_dir(stage);
        crate::bridge::record_native_diag_ring(
            "INFO",
            "SYSTEM",
            "Updater",
            "macOS 更新完成后已清理旧版本备份",
            None,
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn failed_restart_restores_old_bundle_at_the_installed_path() {
        let _guard = crate::bridge::NATIVE_DIAG_RING_TEST_LOCK.lock().unwrap();
        let install = tempfile::tempdir().unwrap();
        let target = install.path().join("Lindo.app");
        let stage = staging_dir(install.path()).unwrap();
        let staged = stage.path().join("Lindo.app");
        for (path, build) in [(&target, "old"), (&staged, "new")] {
            fs::create_dir(path).unwrap();
            fs::write(path.join("version"), build).unwrap();
        }
        let message = replace_and_restart(stage, &target, || {
            assert_eq!(fs::read_to_string(target.join("version")).unwrap(), "new");
            assert_eq!(fs::read_to_string(staged.join("version")).unwrap(), "old");
            io::Error::other("test launch failure")
        });
        assert!(message.contains("已恢复原版本"));
        assert_eq!(fs::read_to_string(target.join("version")).unwrap(), "old");
    }

    #[test]
    fn successful_exec_runs_new_image_and_retires_backup_after_startup() {
        const ROOT_ENV: &str = "LINDO_TEST_EXEC_ROOT";
        if let Some(root) = std::env::var_os(ROOT_ENV) {
            use std::os::unix::process::CommandExt;
            let root = Path::new(&root);
            let target = root.join("Lindo.app");
            if std::env::var_os(BACKUP_ENV).is_some() {
                assert_eq!(fs::read_to_string(target.join("version")).unwrap(), "new");
                cleanup_previous_bundle(&target);
                return;
            }
            let stage = staging_dir(root).unwrap();
            let staged = stage.path().join("Lindo.app");
            fs::create_dir(&staged).unwrap();
            fs::write(staged.join("version"), "new").unwrap();
            fs::hard_link(std::env::current_exe().unwrap(), staged.join("test-runner")).unwrap();
            let mut runner = std::process::Command::new(target.join("test-runner"));
            runner
                .args(std::env::args_os().skip(1))
                .env(BACKUP_ENV, stage.path().file_name().unwrap());
            panic!("{}", replace_and_restart(stage, &target, || runner.exec()));
        }
        let install = tempfile::tempdir().unwrap();
        let target = install.path().join("Lindo.app");
        fs::create_dir(&target).unwrap();
        fs::write(target.join("version"), "old").unwrap();
        let test_name = std::thread::current().name().unwrap().to_owned();
        let run = std::process::Command::new(std::env::current_exe().unwrap())
            .args(["--exact", &test_name])
            .env(ROOT_ENV, install.path())
            .env_remove(BACKUP_ENV)
            .output()
            .unwrap();
        assert!(
            run.status.success(),
            "{}",
            String::from_utf8_lossy(&run.stdout)
        );
        assert_eq!(fs::read_to_string(target.join("version")).unwrap(), "new");
        assert_eq!(fs::read_dir(install.path()).unwrap().count(), 1);
    }

    #[test]
    fn incomplete_stage_cannot_replace_an_installed_bundle() {
        let _guard = crate::bridge::NATIVE_DIAG_RING_TEST_LOCK.lock().unwrap();
        let install = tempfile::tempdir().unwrap();
        let target = install.path().join("Lindo.app");
        fs::create_dir(&target).unwrap();
        let msg = replace_and_restart(staging_dir(install.path()).unwrap(), &target, || {
            panic!("unexpected restart")
        });
        assert!(msg.contains("原版本已保留"));
        assert!(target.is_dir());
    }
}
