"""What yt-dlp's process may reach: the public internet and nothing else."""

import subprocess
import sys
import unittest

from family_downloader.guarded import is_public

PRIVATE = (
    "127.0.0.1", "10.1.2.3", "172.28.14.2", "192.168.0.1", "169.254.169.254", "100.64.0.1",
    "0.0.0.0", "224.0.0.1", "255.255.255.255", "::1", "::", "fe80::1", "fe80::1%eth0", "fd00::1",
    "::ffff:10.0.0.1", "64:ff9b::a00:1", "2002:a00:1::", "ff02::1", "fec0::1", "2001:0:a00:1::1", "2001:db8::1", "localhost",
    "postgres", "",
)  # fmt: skip


def guarded(code: str) -> subprocess.CompletedProcess:
    """Runs the code in a process with the guard as in production."""
    program = "from family_downloader import guarded; guarded.install()\n" + code
    return subprocess.run([sys.executable, "-c", program], capture_output=True, text=True)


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
            "urllib.request.urlopen('http://127.0.0.1/')",
        ):
            with self.subTest(connect):
                done = guarded("import socket, urllib.request\n" + connect)
                self.assertNotEqual(0, done.returncode)
                self.assertIn("not a public address", done.stderr)

    def test_no_program_is_given_an_address(self):
        done = guarded("import subprocess\nsubprocess.run(['echo', '-i', 'http://10.0.0.1/a.m3u8'])")
        self.assertIn("no other program fetches addresses", done.stderr)
        self.assertEqual("", done.stdout)
        done = guarded("import subprocess\nsubprocess.run(['echo', '-i', 'file:video.f1.mp4'])")
        self.assertEqual((0, "-i file:video.f1.mp4\n"), (done.returncode, done.stdout))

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
