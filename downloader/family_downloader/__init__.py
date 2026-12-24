"""The downloader of «Семья» (spec #235): gets the videos of saved Links with yt-dlp.

It asks the app for jobs over HTTPS with its own key and uploads what it got; the app never calls it.
No logins, no cookies, no proxies, nothing that gets around a site's refusal: a refused video stays
a Link. Contract with the app: docs/architecture/backend.md "links"; running it: deployment.md
"The downloader".
"""
