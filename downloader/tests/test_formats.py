"""Which formats are chosen, on lists as sites give them."""

import unittest

from family_downloader.app import Result
from family_downloader.formats import choose

MB = 1_000_000


def video(name, height, vcodec="avc1.4d401f", **more):
    size = {"width": height * 16 // 9, "height": height}
    return {"format_id": name, "vcodec": vcodec, "acodec": "none", "protocol": "https"} | size | more


def sound(name, acodec="mp4a.40.2", **more):
    return {"format_id": name, "vcodec": "none", "acodec": acodec, "protocol": "https"} | more


def names(formats, max_bytes=1000 * MB):
    chosen = choose({"formats": formats}, max_bytes)
    return chosen if isinstance(chosen, Result) else [f["format_id"] for f in chosen]


YOUTUBE = [
    {"format_id": "sb0", "vcodec": "none", "acodec": "none", "protocol": "mhtml"},
    sound("139", "mp4a.40.5", abr=48, filesize=3 * MB),
    sound("140", abr=129, filesize=9 * MB),
    sound("251", "opus", abr=140, filesize=9 * MB),
    {"format_id": "18", "vcodec": "avc1.42001E", "acodec": "mp4a.40.2", "protocol": "https"}
    | {"width": 640, "height": 360, "filesize": 40 * MB},
    video("134", 360, filesize=30 * MB),
    video("136", 720, filesize=90 * MB, tbr=1500),
    video("247", 720, "vp9", filesize=80 * MB),
    video("398", 720, "av01.0.05M.08", filesize=60 * MB),
    video("137", 1080, "avc1.640028", filesize=300 * MB),
]


class FormatsTest(unittest.TestCase):
    def test_the_best_h264_up_to_720p_with_the_best_aac(self):
        self.assertEqual(["136", "140"], names(YOUTUBE))

    def test_the_best_that_fits(self):
        self.assertEqual(["18"], names(YOUTUBE, 60 * MB))
        self.assertEqual(["134", "140"], names(YOUTUBE[:4] + YOUTUBE[5:], 60 * MB))
        self.assertEqual(Result.TOO_LARGE, names(YOUTUBE, 10 * MB))

    def test_720p_is_the_shorter_side(self):
        upright = [video("a", 1280, width=720), video("b", 1920, width=1080)]
        self.assertEqual(["a"], names(upright))

    def test_nothing_that_would_have_to_be_transcoded(self):
        self.assertEqual(Result.FAILED, names([video("a", 720, "vp9"), sound("b")]))
        self.assertEqual(Result.FAILED, names([video("a", 1080), sound("b")]))
        # Its sound can't be kept: no silent copy of it instead.
        self.assertEqual(Result.FAILED, names([video("a", 720), sound("b", "opus")]))
        self.assertEqual(Result.FAILED, names([video("a", 720, acodec="mp4a.40.34")]))
        self.assertEqual(Result.FAILED, names([]))
        self.assertEqual(Result.FAILED, names([YOUTUBE[0]]))

    def test_a_video_without_any_sound_is_taken_as_it_is(self):
        self.assertEqual(["a"], names([video("a", 720)]))

    def test_only_sound_is_no_video(self):
        self.assertEqual(Result.NOT_VIDEO, names([sound("a"), sound("b", "mp3")]))

    def test_what_is_protected_or_needs_another_program_is_left(self):
        self.assertEqual(Result.FAILED, names([video("a", 720, has_drm=True)]))
        self.assertEqual(Result.FAILED, names([video("a", 720, protocol="m3u8")]))
        self.assertEqual(Result.FAILED, names([video("a", 720, protocol="rtmp")]))

    def test_the_original_sound_before_a_dubbed_one(self):
        sounds = [
            sound("140-1", abr=200, language_preference=-1),
            sound("140-0", abr=129, language_preference=10),
            sound("140-drc", abr=130, language_preference=10),
        ]
        self.assertEqual(["136", "140-0"], names([YOUTUBE[6], *sounds]))

    def test_one_that_says_nothing_of_itself_comes_last(self):
        untold = {"format_id": "0", "ext": "mp4", "protocol": "https", "width": 720, "height": 1280}
        self.assertEqual(["0"], names([untold, sound("a", "opus")]))
        self.assertEqual(["18"], names([untold, YOUTUBE[4]]))

    def test_an_estimate_is_believed_only_when_far_over(self):
        estimated = [video("a", 720, acodec="aac", filesize_approx=110 * MB)]
        self.assertEqual(["a"], names(estimated, 100 * MB))
        self.assertEqual(Result.TOO_LARGE, names(estimated, 90 * MB))


if __name__ == "__main__":
    unittest.main()
