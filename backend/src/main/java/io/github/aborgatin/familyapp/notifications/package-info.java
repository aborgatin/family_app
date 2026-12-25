/**
 * The {@code notifications} module (spec #104): push subscriptions, the Notifications switch's
 * effect, the push gateway, pending Batches, Reminders, the scheduler step, Mute and Announcements
 * (spec #120), the month Reminder (spec #151), the dose Notification (spec #128) and Idea
 * Notifications (spec #189), and Notifications about Links with the Mute of a Folder (spec #235).
 * Types in this package are the module's public API ({@link Pushes}, {@link SchedulerStep}, {@link
 * PushMessage}, {@link Urgency}, the {@link PushGateway} seam tests replace with a fake, with its
 * {@link PushSubscription} and {@link PushResult}, and the {@link AnnouncementCatalog} seam tests
 * replace with entries of their own, with its {@link Announcement}, and {@link UnratedMonths},
 * which {@code goals} implements for the month Reminder (spec #151)); sub-packages are internal
 * (CODING_STANDARDS M1). Dependencies: {@code notifications → family} (Members, the switch, the
 * session), {@code notifications → lists} (its events and query API), {@code notifications → sync}
 * (the {@code mute} and {@code folder_mute} tables), {@code notifications → medical} (its {@code
 * MedicineDoseLogged} event), {@code notifications → ideas} (its Idea events), {@code notifications
 * → links} (its events and query API), {@code notifications → lessons} ({@code Courses}, for the
 * Reminder of a Course due a Payment, spec #330), {@code notifications → home} ({@code
 * ModuleChoices}, for a Trial Module), {@code notifications → error}.
 */
@ApplicationModule(displayName = "Notifications")
package io.github.aborgatin.familyapp.notifications;

import org.springframework.modulith.ApplicationModule;
