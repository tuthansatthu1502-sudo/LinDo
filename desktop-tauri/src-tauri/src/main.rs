#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    #[cfg(target_os = "linux")]
    {
        // Guard against full /tmp quota causing GTK image-missing assertion abort on Ubuntu.
        lindo_desktop_lib::ensure_healthy_linux_tmpdir_before_gtk();
        // Guard against WebKitGTK DMABUF blank-window rendering bugs on proprietary NVIDIA drivers under Wayland
        if std::env::var_os("WEBKIT_DISABLE_DMABUF_RENDERER").is_none()
            && std::path::Path::new("/proc/driver/nvidia/version").exists()
        {
            std::env::set_var("WEBKIT_DISABLE_DMABUF_RENDERER", "1");
        }
    }
    lindo_desktop_lib::run()
}
