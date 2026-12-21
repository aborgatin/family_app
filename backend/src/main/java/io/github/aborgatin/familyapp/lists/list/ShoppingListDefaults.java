package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.family.FirstMemberRegistered;
import io.github.aborgatin.familyapp.lists.ListKind;
import io.github.aborgatin.familyapp.lists.Visibility;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Default Shopping lists (spec #4 "Defaults"; ticket #76): Супермаркет with the Unnamed
 * category first, then «Еда» and «Бытовая химия», and Аптека with only the Unnamed category, both
 * Shared and owned by the first Member. Unlike the Child field Defaults they come from
 * registration, not a migration, because a List needs an Owner; so they are written once per
 * installation, inside the bootstrap transaction (which already holds the Family lock), and never
 * on Invite registration. Ids are made here, on the server. Afterwards they are ordinary Lists and
 * Categories. Аптека starts with a pink pill as its List icon (spec #13, ticket #212); Супермаркет
 * keeps the Shopping kind's icon. Both start pinned to the first Member's Home (spec #13, ticket
 * #214). An installation already running keeps its Lists as they are.
 */
@Component
class ShoppingListDefaults {

  private final Clock clock;
  private final ListRepository lists;
  private final CategoryRepository categories;
  private final PinService pins;

  ShoppingListDefaults(
      ListRepository lists, CategoryRepository categories, PinService pins, Clock clock) {
    this.clock = clock;
    this.lists = lists;
    this.categories = categories;
    this.pins = pins;
  }

  @EventListener
  void onFirstMemberRegistered(FirstMemberRegistered event) {
    UUID supermarket = create(event.memberId(), "Супермаркет", 0);
    category(supermarket, "Еда", 1);
    category(supermarket, "Бытовая химия", 2);
    UUID pharmacy = create(event.memberId(), "Аптека", 0, "pill", "pink");
    pins.pinForFirstMember(event.memberId(), List.of(supermarket, pharmacy));
  }

  private UUID create(UUID ownerId, String name, double unnamedCategoryPosition) {
    return create(ownerId, name, unnamedCategoryPosition, null, null);
  }

  /**
   * A Default list; with no {@code icon} and {@code iconColor} it shows its kind's icon. Codes
   * outside {@link ListIcons} fail the bootstrap rather than reach the clients.
   */
  private UUID create(
      UUID ownerId,
      String name,
      double unnamedCategoryPosition,
      @Nullable String icon,
      @Nullable String iconColor) {
    ListEntity list =
        new ListEntity(
            UUID.randomUUID(),
            ownerId,
            null,
            null,
            clock.instant(),
            new ListDetails(name, ListKind.SHOPPING, Visibility.SHARED, unnamedCategoryPosition));
    if ((icon != null && !ListIcons.PICTURES.contains(icon))
        || (iconColor != null && !ListIcons.COLORS.contains(iconColor))) {
      throw new IllegalArgumentException("Not a List icon: " + icon + " / " + iconColor);
    }
    list.icon(icon);
    list.iconColor(iconColor);
    return lists.saveAndFlush(list).id();
  }

  private void category(UUID listId, String name, double position) {
    categories.saveAndFlush(
        new CategoryEntity(UUID.randomUUID(), listId, new CategoryDetails(name, position)));
  }
}
