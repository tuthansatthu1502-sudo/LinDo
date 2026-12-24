import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import render_download_matrix as rdm


class RenderDownloadMatrixPortableTest(unittest.TestCase):
    def test_resolves_windows_portable_zips_without_breaking_macos_links(self):
        assets = [
            "lindo-1.1.75-build224.apk",
            "Lindo-1.1.75-windows-x64-setup.exe",
            "Lindo-1.1.75-windows-x64.msi",
            "Lindo-1.1.75-windows-x64-portable.zip",
            "Lindo-1.1.75-windows-arm64-setup.exe",
            "Lindo-1.1.75-windows-arm64.msi",
            "Lindo-1.1.75-windows-arm64-portable.zip",
            "Lindo-1.1.75-macos-arm64.dmg",
            "Lindo-1.1.75-macos-x64.dmg",
            "Lindo-1.1.75-macos-x64.zip",
        ]
        urls = rdm.resolve_asset_urls("lucaslus/LinDo", "v1.1.75", assets, strict_existing=True)
        self.assertTrue(urls["win_portable"].endswith("Lindo-1.1.75-windows-x64-portable.zip"))
        self.assertTrue(urls["win_portable_arm64"].endswith("Lindo-1.1.75-windows-arm64-portable.zip"))
        self.assertTrue(urls["mac_x64"].endswith("Lindo-1.1.75-macos-x64.dmg"))
        table = rdm.render_os_table(urls, badges=True)
        self.assertIn("便携免安装 ZIP · x64", table)
        self.assertIn("便携免安装 ZIP · arm64", table)

    def test_omits_portable_links_when_release_has_no_portable_zip(self):
        assets = [
            "Lindo-1.1.74-windows-x64-setup.exe",
            "Lindo-1.1.74-windows-x64.msi",
        ]
        urls = rdm.resolve_asset_urls("lucaslus/LinDo", "v1.1.74", assets, strict_existing=True)
        self.assertEqual(urls["win_portable"], "")
        self.assertEqual(urls["win_portable_arm64"], "")
        table = rdm.render_os_table(urls, badges=False)
        self.assertNotIn("便携免安装", table)


if __name__ == "__main__":
    unittest.main()
