"""The real `fetching`, which may also reach one port of this computer: `fake_fetching.py <port>`."""

import sys

from family_downloader import fetching

if __name__ == "__main__":
    fetching.main(allowed={("127.0.0.1", int(sys.argv[1]))})
