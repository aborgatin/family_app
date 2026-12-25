package io.github.aborgatin.familyapp.links.page;

import io.github.aborgatin.familyapp.links.preview.PageFetch;
import io.github.aborgatin.familyapp.links.preview.PageFetch.NotReadException;
import io.github.aborgatin.familyapp.links.preview.PageTexts;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Telegram's public channels. A post's own page has only the channel's name, so the one made to be
 * embedded in other sites is read: the whole post in HTML, an album's pictures together from the
 * address of any of them.
 */
@Component
class TelegramReader implements SourceReader {

  private static final Pattern HOST = Pattern.compile("(www\\.)?(t|telegram)\\.me");

  /** With {@code /s/}, the post among its channel's others. A private channel's is no name. */
  private static final Pattern POST = Pattern.compile("(?:/s)?/([A-Za-z]\\w{3,31})/(\\d+)/?");

  /** An album's too; not the pictures of a post it quotes or a site it names. */
  private static final String VIDEO = "tgme_widget_message_video_player";

  private static final String MEDIA = ".tgme_widget_message_photo_wrap, ." + VIDEO;

  private static final Pattern BACKGROUND =
      Pattern.compile("background-image:\\s*url\\(['\"]?([^'\")]+)");

  @Override
  public boolean knows(URI address) {
    return HOST.matcher(address.getHost().toLowerCase(Locale.ROOT)).matches()
        && POST.matcher(address.getPath()).matches();
  }

  @Override
  public Optional<KeptContent> read(URI address, PageFetch pages) throws NotReadException {
    Matcher post = POST.matcher(address.getPath());
    if (!post.matches()) {
      return Optional.empty();
    }
    URI embed =
        URI.create("https://t.me/%s/%s?embed=1&mode=tme".formatted(post.group(1), post.group(2)));
    Element html = pages.get(embed).html();
    // A removed post and a channel that isn't public have an error there, with status 200.
    String author = html.select(".tgme_widget_message_owner_name").text();
    if (author.isBlank()) {
      throw NotReadException.refusal("a page without the post");
    }
    PagePart part = PagePart.post(text(html), media(html));
    if (part.text().isBlank() && part.media().isEmpty()) {
      if (html.selectFirst(".message_media_not_supported") != null) {
        throw NotReadException.refusal("a post shown in the app alone");
      }
      return Optional.empty(); // A poll, say.
    }
    return Optional.of(new KeptContent(author, List.of(part), false));
  }

  private static List<PageMedia> media(Element html) {
    List<PageMedia> media = new ArrayList<>();
    for (Element one : html.select(MEDIA)) {
      media.add(
          one.hasClass(VIDEO)
              ? PageMedia.of(
                  KeptMedia.Kind.VIDEO,
                  background(one.selectFirst(".tgme_widget_message_video_thumb")))
              : PageMedia.of(KeptMedia.Kind.PICTURE, background(one)));
    }
    return media;
  }

  @Nullable
  private static String background(@Nullable Element element) {
    Matcher background = BACKGROUND.matcher(element == null ? "" : element.attr("style"));
    return background.find() ? background.group(1) : null;
  }

  /** The post's text, the address after any words that lead to one. */
  private static String text(Element html) {
    Element text = html.selectFirst(".js-message_text");
    if (text == null) {
      return "";
    }
    for (Element link : text.select("a[href]")) {
      String shown = link.wholeText();
      String address = link.attr("href");
      if (!PageTexts.printable(shown).isBlank()
          && PageFetch.address(address).isPresent()
          && !says(shown.strip(), address)) {
        link.appendChild(new TextNode(" (" + address + ")"));
      }
    }
    // Telegram puts such spaces where the author had others: a search would miss the words.
    return text.wholeText().replace('\u00a0', ' ');
  }

  /** Whether what is shown is the address itself, or the account at it. */
  private static boolean says(String shown, String address) {
    String written = shown.startsWith("@") ? "t.me/" + shown.substring(1) : shown;
    return bare(written).equals(bare(address));
  }

  /** The address without what people leave out of one. */
  private static String bare(String address) {
    String full = address.matches("(?i)https?://.*") ? address : "https://" + address;
    return PageFetch.address(full)
        .map(uri -> uri.toString().replaceFirst("https?://", "").replaceFirst("/$", ""))
        .orElse(address);
  }
}
