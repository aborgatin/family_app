package io.github.aborgatin.familyapp.links;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A made-up embed page of a public channel's post in Telegram (spec #305, ticket #313), of the
 * shape the real ones have as far as the app reads them, with what it must not take for the post's
 * own around it: the channel's picture, a quoted post, a preview of a site, reactions.
 */
final class TelegramPage {

  static final String CHANNEL = "marina_pechet";
  static final String NAME = "Марина печёт & варит";

  private static final String LOGO = "background-image:url('//telegram.example/logo.png')";

  private final String text;
  private List<String> media = List.of();

  private TelegramPage(String text) {
    this.text = text;
  }

  /** The address of the channel's post of this number, as Telegram's own «Copy link» gives it. */
  static String address(int number) {
    return "https://t.me/" + CHANNEL + "/" + number;
  }

  /** The address of the page the app reads it from. */
  static String embed(int number) {
    return address(number) + "?embed=1&mode=tme";
  }

  /** A post with this text, in Telegram's markup; none when it is empty. */
  static TelegramPage of(String markup) {
    return new TelegramPage(markup);
  }

  /** The post shows these, {@link #picture}s and {@link #video}s say; several make an album. */
  TelegramPage shows(String... media) {
    this.media = List.of(media);
    return this;
  }

  static String picture(String address) {
    return """
        <a class="tgme_widget_message_photo_wrap 51 11_46" href="https://t.me/marina_pechet/7"
          style="width:800px;background-image:url('%s')">
          <div class="tgme_widget_message_photo" style="padding-top:100%%"></div></a>
        """
        .formatted(address.replace("&", "&amp;"));
  }

  /** A video, with a cover at this address. */
  static String video(String cover) {
    return videoOf(
        "<i class=\"tgme_widget_message_video_thumb\" style=\"background-image:url('%s')\"></i>"
            .formatted(cover.replace("&", "&amp;")));
  }

  /** A video without a cover. */
  static String videoAlone() {
    return videoOf("");
  }

  /** A round video message, with a cover at this address. */
  static String roundVideo(String cover) {
    return """
        <div class="tgme_widget_message_roundvideo_player js-message_roundvideo_player">
          <i class="tgme_widget_message_roundvideo_thumb" style="background-image:url('%s')"></i>
          <div class="tgme_widget_message_roundvideo_wrap"></div></div>
        """
        .formatted(cover.replace("&", "&amp;"));
  }

  /** Something else, by the end of its class: a {@code poll}, say. */
  static String something(String kind) {
    return "<div class=\"tgme_widget_message_" + kind + "\">Что-то</div>";
  }

  /** What stands in a post for something Telegram shows only in its own app. */
  static String notShown() {
    return "<div class=\"message_media_not_supported_wrap\">"
        + "<div class=\"message_media_not_supported\">"
        + "<div class=\"message_media_not_supported_label\">Please open Telegram to view this"
        + " post</div></div></div>";
  }

  private static String videoOf(String cover) {
    return """
        <a class="tgme_widget_message_video_player not_supported js-message_video_player"
          href="https://t.me/marina_pechet/7">%s
          <div class="tgme_widget_message_video_wrap" style="width:1920px;padding-top:56%%"></div>
          <time class="message_video_duration">1:53</time>
          <div class="message_media_not_supported_wrap"><div class="message_media_not_supported">
            <div class="message_media_not_supported_label">Media is too big</div>
            <span class="message_media_view_in_telegram">VIEW IN TELEGRAM</span></div></div></a>
        """
        .formatted(cover);
  }

  /** What Telegram answers, with status 200, instead of a post it doesn't show. */
  static String error(String markup) {
    return page(
        "err_message",
        "",
        "<div class=\"tgme_widget_message_error\" dir=\"auto\">" + markup + "</div>");
  }

  String html() {
    return page(
        "", "data-post=\"marina_pechet/7\"", author() + quoted() + shown() + said() + around());
  }

  private String shown() {
    return media.size() < 2
        ? String.join("", media)
        : media.stream()
            .map(one -> one.replace("photo_wrap 51 11_46", "photo_wrap grouped_media_wrap blured"))
            .collect(
                Collectors.joining(
                    "",
                    "<div class=\"tgme_widget_message_grouped_wrap\">"
                        + "<div class=\"tgme_widget_message_grouped_layer\">",
                    "</div></div>"));
  }

  /** An album's text is in two elements, one in the other. */
  private String said() {
    String open = "<div class=\"tgme_widget_message_text js-message_text\" dir=\"auto\">";
    if (text.isEmpty()) {
      return "";
    }
    return media.size() < 2 ? open + text + "</div>" : open + open + text + "</div></div>";
  }

  private static String author() {
    return """
        <div class="tgme_widget_message_author accent_color">
          <a class="tgme_widget_message_owner_name" href="https://t.me/marina_pechet"
            ><span dir="auto">Марина печёт &amp; варит</span></a
          ><a class="tgme_widget_message_owner_labels"><i class="verified-icon"> ✔</i></a></div>
        """;
  }

  private static String quoted() {
    return """
        <a class="tgme_widget_message_reply" href="https://t.me/marina_pechet/3">
          <i class="tgme_widget_message_reply_thumb" style="%s"></i>
          <div class="tgme_widget_message_author"><span class="tgme_widget_message_author_name"
            >Кто-то другой</span></div>
          <div class="tgme_widget_message_text js-message_reply_text">Чужие слова</div></a>
        """
        .formatted(LOGO);
  }

  private static String around() {
    return """
        <a class="tgme_widget_message_link_preview" href="https://site.example/">
          <i class="link_preview_image" style="%s"></i>
          <div class="link_preview_title">Чужой сайт</div></a>
        <div class="tgme_widget_message_reactions"><span class="tgme_reaction"
          ><i class="emoji" style="%s"><b>❤</b></i>39</span></div>
        <div class="tgme_widget_message_footer"><span class="tgme_widget_message_views">1.6K</span
          ></div>
        """
        .formatted(LOGO, LOGO);
  }

  private static String page(String kind, String post, String bubble) {
    return Arrays.asList(
            "<!DOCTYPE html><html><head><title>Telegram Widget</title></head>",
            "<body class=\"widget_frame_base tgme_widget\">",
            "<div class=\"tgme_widget_message js-widget_message " + kind + "\" " + post + ">",
            "<div class=\"tgme_widget_message_user\"><i class=\"tgme_widget_message_user_photo\">",
            "<img src=\"https://telegram.example/face.jpg\"></i></div>",
            "<div class=\"tgme_widget_message_bubble\">",
            bubble,
            "</div></div></body></html>")
        .stream()
        .collect(Collectors.joining("\n"));
  }
}
