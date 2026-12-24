"""What yt-dlp's own extractors say of posts with a video, without one, and refused.

The real ones of the image's yt-dlp, against answers cut down to what they read. A newer yt-dlp may
ask its site otherwise: then these answers are to be written anew.
"""

import json

from .fakes import Media, Redirect
from .test_jobs import JobsCase


class XTest(JobsCase):
    POST = "https://x.com/anna/status/1577855540407197696"

    def post(self, result: dict) -> None:
        self.api({"data": {"tweetResult": {"result": result}}})
        self.run_job(self.POST)

    def api(self, answer: dict | int) -> None:
        self.site.real["api.x.com/1.1/guest/activate.json"] = {"guest_token": "1"}
        self.site.real["x.com/i/api/graphql/"] = answer

    def tweet(self, **legacy) -> dict:
        text = {"full_text": "Привет", "entities": {}, "created_at": "Tue Dec 22 09:00:00 +0000 2026"}
        return {"__typename": "Tweet", "legacy": text | legacy}

    def test_a_video(self):
        variants = [{"content_type": "video/mp4", "url": "https://video.twimg.com/1/320x180/a.mp4"}]
        video = {"id_str": "1", "type": "video"}
        video["video_info"] = {"duration_millis": 2000, "variants": variants}
        self.site.real["video.twimg.com/"] = Media.folder() / "both.mp4"
        self.post(self.tweet(extended_entities={"media": [video]}))
        self.assertKept({"h264", "aac"})

    def test_text_and_photos_are_no_video(self):
        photo = {"id_str": "1", "type": "photo", "media_url_https": "https://pbs.twimg.com/1.jpg"}
        for post in (self.tweet(), self.tweet(extended_entities={"media": [photo]})):
            with self.subTest(post):
                self.app.said.clear()
                self.post(post)
                self.assertEqual([("result", "NOT_VIDEO")], self.without_going(), self.lines)

    def test_refused(self):
        login, unknown = "it asks for a login", "for a reason not known here"
        for reason, why in (("Protected", login), ("NsfwLoggedOut", login), ("Suspended", unknown)):
            with self.subTest(reason):
                self.app.said.clear()
                self.post({"__typename": "TweetUnavailable", "reason": reason})
                self.assertRefused(f"[twitter] {why}")
        self.app.said.clear()
        self.api({"errors": [{"message": "Not authorized to view the specified user."}]})
        self.run_job(self.POST)
        self.assertRefused(f"[twitter] {login}")

    def test_an_answer_without_a_post_is_a_refusal(self):
        """yt-dlp says of it what it says of a post without a video."""
        for post in ({}, {"__typename": "Tweet", "legacy": {}}):
            with self.subTest(post):
                self.app.said.clear()
                self.post(post)
                self.assertRefused("(not shown)")

    def test_too_many_requests_say_nothing_of_the_post(self):
        """yt-dlp then asks another endpoint, which leaves out what a login is needed for."""
        self.api(429)
        self.site.real["cdn.syndication.twimg.com/"] = {"__typename": "TweetTombstone", "text": ""}
        self.run_job(self.POST)
        self.assertRefused("[twitter] too many requests")


class TelegramTest(JobsCase):
    POST = "https://t.me/anna/7"
    TIME = '<a class="tgme_widget_message_date" href="https://t.me/anna/7"><time datetime="2026-12-22T09:00:00+00:00" class="time">09:00</time></a>'
    TEXT = '<div class="tgme_widget_message_text js-message_text">Привет</div>'

    def post(self, body: str) -> None:
        self.site.real["t.me/anna/7"] = f"<html><body>{body}</body></html>"
        self.run_job(self.POST)

    def video(self, tag: str) -> str:
        return (
            f'<a class="tgme_widget_message_video_player" href="{self.POST}">{tag}'
            '<time class="message_video_duration">0:02</time></a>' + self.TEXT + self.TIME
        )

    def test_a_video(self):
        self.site.real["cdn4.telesco.pe/"] = Media.folder() / "both.mp4"
        self.post(self.video('<video src="https://cdn4.telesco.pe/file/a.mp4?token=1"></video>'))
        self.assertKept({"h264", "aac"})

    def test_text_and_photos_are_no_video(self):
        photo = '<a class="tgme_widget_message_photo_wrap" href="https://t.me/anna/7"></a>'
        for body in (self.TEXT + self.TIME, photo + self.TIME):
            with self.subTest(body):
                self.app.said.clear()
                self.post(body)
                self.assertEqual([("result", "NOT_VIDEO")], self.without_going(), self.lines)

    def test_refused(self):
        for body in (
            self.video('<div class="message_media_not_supported">Please open Telegram</div>'),
            '<div class="tgme_widget_message_error">Post not found</div>',
        ):
            with self.subTest(body):
                self.app.said.clear()
                self.post(body)
                self.assertRefused("[telegram:embed]")
        self.app.said.clear()
        self.site.real["t.me/anna/7"] = 403
        self.run_job(self.POST)
        self.assertRefused("[telegram:embed] it answered 403")


class InstagramTest(JobsCase):
    POST = "https://www.instagram.com/p/BQ0eAlwhDrw/"

    def post(self, media: dict | None) -> None:
        polaris = {"if_not_gated_logged_out": media}
        relay = ["RelayPrefetchedStreamCache", "next", [], [
            "x", {"__bbox": {"result": {"data": {"xig_polaris_media": polaris}}}},
        ]]
        sent = {"require": [["S", "handle", None, [{"__bbox": {"require": [relay]}}]]]}
        self.site.real |= {
            "www.instagram.com/api/v1/web/get_ruling_for_content/": {"status": "ok"},
            "www.instagram.com/p/": f'<script type="application/json" data-sjs>{json.dumps(sent)}</script>',
            "www.instagram.com/": '<script id="__eqmc" type="application/json">{"l":"lsd"}</script>',
        }
        self.run_job(self.POST)

    PHOTO = {"pk": "1", "media_type": 1, "user": {"username": "anna", "pk": "2"}}
    VIDEO = {
        "pk": "1",
        "media_type": 2,
        "user": {"username": "anna", "pk": "2"},
        "video_duration": 2.0,
        "video_versions": [
            {"type": 101, "url": "https://scontent.cdninstagram.com/a.mp4", "width": 320, "height": 180}
        ],
    }

    def test_a_video(self):
        self.site.real["scontent.cdninstagram.com/"] = Media.folder() / "both.mp4"
        self.post(self.VIDEO)
        self.assertKept({"h264", "aac"})

    def test_photos_are_no_video(self):
        for post in (self.PHOTO, self.PHOTO | {"carousel_media": [self.PHOTO, self.PHOTO]}):
            with self.subTest(post):
                self.app.said.clear()
                self.post(post)
                self.assertEqual([("result", "NOT_VIDEO")], self.without_going(), self.lines)

    def test_the_one_video_among_photos(self):
        self.site.real["scontent.cdninstagram.com/"] = Media.folder() / "both.mp4"
        self.post(self.PHOTO | {"carousel_media": [self.PHOTO, self.PHOTO, self.PHOTO, self.VIDEO]})
        self.assertKept({"h264", "aac"})

    def test_a_video_not_given_is_a_refusal(self):
        video = self.VIDEO | {"video_versions": []}
        for post in (
            video,
            self.PHOTO | {"carousel_media": [self.PHOTO, video]},
            self.PHOTO | {"carousel_media": [video, video]},
        ):
            with self.subTest(post):
                self.app.said.clear()
                self.post(post)
                self.assertRefused("(a video not given)")

    def test_refused(self):
        self.post(None)
        self.assertRefused("[Instagram] it asks for a login")
        self.app.said.clear()
        self.site.real["www.instagram.com/p/"] = Redirect(
            self.site.url + "/real/www.instagram.com/accounts/login/"
        )
        self.run_job(self.POST)
        self.assertRefused("[Instagram] it asks for a login")


class YouTubeTest(JobsCase):
    VIDEO = "https://www.youtube.com/watch?v=BaW_jenozKc"

    def video(self, player: dict) -> None:
        self.site.real["www.youtube.com/youtubei/v1/player"] = player
        data = {"contents": {"twoColumnWatchNextResults": {}}}
        self.site.real["www.youtube.com/watch"] = (
            f"<html><script>var ytInitialPlayerResponse = {json.dumps(player)};</script>"
            f"<script>var ytInitialData = {json.dumps(data)};</script></html>"
        )
        self.run_job(self.VIDEO)

    def test_a_video(self):
        self.site.real["rr1.googlevideo.com/video"] = Media.folder() / "video.mp4"
        self.site.real["rr1.googlevideo.com/sound"] = Media.folder() / "sound.m4a"
        video = {"itag": 134, "url": "https://rr1.googlevideo.com/video?a=1", "width": 320, "height": 180}
        video |= {"mimeType": 'video/mp4; codecs="avc1.4d401e"', "bitrate": 1000}
        sound = {"itag": 140, "url": "https://rr1.googlevideo.com/sound?a=1", "bitrate": 1000}
        sound |= {"mimeType": 'audio/mp4; codecs="mp4a.40.2"', "audioQuality": "AUDIO_QUALITY_MEDIUM"}
        self.video(
            {
                "playabilityStatus": {"status": "OK"},
                "videoDetails": {"videoId": "BaW_jenozKc", "title": "Фильм", "lengthSeconds": "2"},
                "streamingData": {"adaptiveFormats": [video, sound]},
            }
        )
        self.assertKept({"h264", "aac"})

    def test_refused(self):
        for status, reason, why in (
            ("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot", "it asks for a login"),
            ("LOGIN_REQUIRED", "This video is private", "it is private"),
            ("ERROR", "Video unavailable", "it isn't there"),
        ):
            with self.subTest(reason):
                self.app.said.clear()
                self.video({"playabilityStatus": {"status": status, "reason": reason}})
                self.assertRefused(f"[youtube] {why}")

    def test_a_post_with_a_picture_is_no_video(self):
        post = {"backstagePostRenderer": {"postId": "Ugkx1", "contentText": {"runs": [{"text": "x"}]}}}
        items = [{"itemSectionRenderer": {"contents": [{"backstagePostThreadRenderer": {"post": post}}]}}]
        tab = {"tabRenderer": {"selected": True, "content": {"sectionListRenderer": {"contents": items}}}}
        data = {"contents": {"twoColumnBrowseResultsRenderer": {"tabs": [tab]}}}
        self.site.real["www.youtube.com/post/"] = (
            f"<html><script>var ytInitialData = {json.dumps(data)};</script></html>"
        )
        self.run_job("https://www.youtube.com/post/Ugkx1")
        self.assertEqual([("result", "NOT_VIDEO")], self.without_going(), self.lines)
