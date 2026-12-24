"""What yt-dlp's process may reach: the public internet and nothing else."""

import subprocess
import sys
import unittest

from family_downloader.guarded import is_public

from .fakes import Media

PRIVATE = (
    "127.0.0.1", "10.1.2.3", "172.28.14.2", "192.168.0.1", "169.254.169.254", "100.64.0.1",
    "0.0.0.0", "224.0.0.1", "255.255.255.255", "::1", "::", "fe80::1", "fe80::1%eth0", "fd00::1",
    "::ffff:10.0.0.1", "64:ff9b::a00:1", "2002:a00:1::", "ff02::1", "fec0::1", "2001:0:a00:1::1", "2001:db8::1", "localhost",
    "2002:c0a8:101::1", "::192.168.1.1", "::ffff:192.168.1.1", "64:ff9b::c0a8:101", "64:ff9b:1::c0a8:101",
    "fe80::1%en0", "postgres", "router.local", "",
)  # fmt: skip


def guarded(code: str, *arguments: str) -> subprocess.CompletedProcess:
    """Runs the code in a process with the guard as in production."""
    program = "from family_downloader import guarded; guarded.install()\n" + code
    return subprocess.run([sys.executable, "-c", program, *arguments], capture_output=True, text=True)


class GuardTest(unittest.TestCase):
    def test_only_public_addresses_are_public(self):
        for address in PRIVATE:
            with self.subTest(address):
                self.assertFalse(is_public(address))
        for address in ("1.1.1.1", "142.250.1.1", "2606:4700::1111", "::ffff:1.1.1.1", "64:ff9b::101:101"):
            with self.subTest(address):
                self.assertTrue(is_public(address))

    def test_no_connection_of_the_process_goes_inside(self):
        for connect in (
            "socket.create_connection(('127.0.0.1', 80))",
            "socket.create_connection(('localhost', 80))",
            "socket.socket().connect_ex(('10.0.0.1', 80))",
            "socket.socket().connect(('localhost', 80))",
            "socket.socket(socket.AF_UNIX).connect('/var/run/docker.sock')",
            "socket.socket(type=socket.SOCK_DGRAM).sendto(b'', ('10.0.0.1', 53))",
            "socket.socket(type=socket.SOCK_DGRAM).sendmsg([b''], [], 0, ('10.0.0.1', 53))",
            "socket.socket(socket.AF_INET6).connect(('fe80::1', 80, 0, 1))",
            "urllib.request.urlopen('http://127.0.0.1/')",
        ):
            with self.subTest(connect):
                done = guarded("import socket, urllib.request\n" + connect)
                self.assertNotEqual(0, done.returncode)
                self.assertIn("not a public address", done.stderr)

    def test_no_program_is_given_an_address(self):
        done = guarded("import subprocess\nsubprocess.run(['ffmpeg', '-i', 'http://10.0.0.1/a.m3u8'])")
        self.assertIn("no other program fetches addresses", done.stderr)
        self.assertEqual("", done.stdout)
        done = guarded("import subprocess\nsubprocess.run(['ffmpeg', '-i', 'file:video.f1.mp4'])")
        self.assertIn("No such file", done.stderr)

    def test_whatever_yt_dlp_has_ffmpeg_read_is_no_list_of_other_files(self):
        """Its own steps don't all take options for it, as the one that looks at joined pieces."""
        folder = Media.folder()
        code = (
            "import sys, yt_dlp\n"
            "from yt_dlp.postprocessor.ffmpeg import FFmpegPostProcessor\n"
            "tool = FFmpegPostProcessor(yt_dlp.YoutubeDL({'quiet': True}))\n"
            "for file in sys.argv[1:]:\n"
            "    kind = tool.get_metadata_object(file).get('format', {}).get('format_name')\n"
            "    try: tool.run_ffmpeg(file, file + '.copy.mp4', ['-c', 'copy'])\n"
            "    except yt_dlp.utils.PostProcessingError: copied = False\n"
            "    else: copied = True\n"
            "    print(tool.get_audio_codec(file), kind, copied)\n"
        )
        lists = [str(folder / name) for name in ("dash.mp4", "concat.mp4", "trap.mp4")]
        done = guarded(code, *lists, str(folder / "both.mp4"))
        self.assertEqual(
            ["None None False"] * 3 + ["aac mov,mp4,m4a,3gp,3g2,mj2 True"],
            done.stdout.splitlines(),
            done.stderr,
        )

    def test_the_real_yt_dlp_starts_under_it(self):
        command = [sys.executable, "-m", "family_downloader.guarded"]
        done = subprocess.run(
            [*command, "--ignore-config", "--proxy=", "--ies=default,-generic"]
            + ["--dump-single-json", "--", "http://127.0.0.1/video"],
            capture_output=True,
            text=True,
        )
        self.assertIn("No suitable extractor", done.stderr)


if __name__ == "__main__":
    unittest.main()
