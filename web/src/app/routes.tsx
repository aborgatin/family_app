import type { RouteObject } from 'react-router';
import {
  ACTIONS_PATH,
  AssistantActionsPage,
  AssistantsPage,
  ASSISTANTS_SETTINGS_PATH,
  CONSENT_PATH,
  ConsentPage,
} from '@/features/assistants';
import {
  AuthGuard,
  INVITE_PATH,
  InvitePage,
  LoginPage,
  RESET_PASSWORD_PATH,
  ResetPasswordPage,
  SetupPage,
} from '@/features/auth';
import { CHILD_FIELDS_SETTINGS_PATH, ChildFieldsPage } from '@/features/child-fields';
import { CHILD_PATH, CHILD_SETTINGS_PATH, ChildPage, ChildSettingsPage } from '@/features/children';
import {
  HOME_PATH,
  HomePage,
  HOME_CHOICES_PATH,
  HomeChoicesPage,
  useModuleOn,
} from '@/features/home';
import { IDEA_PATH, IDEAS_PATH, IdeaPage, IdeasPage } from '@/features/ideas';
import {
  ChildCoursesSection,
  COURSE_PATH,
  CoursePage,
  FINISHED_COURSES_PATH,
  FinishedCoursesPage,
  LESSONS_PATH,
  LessonsPage,
} from '@/features/lessons';
import {
  DEVICE_VIDEOS_PATH,
  DeviceVideoKeeper,
  DeviceVideosPage,
  FOLDER_PATH,
  FOLDER_SETTINGS_PATH,
  FolderPage,
  FolderSettingsPage,
  LINK_PATH,
  LINK_READING_PATH,
  LinkPage,
  LinkReadingPage,
  LINKS_PATH,
  LinksPage,
  PostPictureKeeper,
  SHORTCUT_SETTINGS_PATH,
  ShortcutKeysPage,
} from '@/features/links';
import {
  CategoriesPage,
  DeletedListToast,
  DoneEarlierPage,
  ItemPage,
  LIST_CATEGORIES_PATH,
  LIST_DONE_EARLIER_PATH,
  LIST_ITEM_PATH,
  LIST_PATH,
  LIST_SETTINGS_PATH,
  ListPage,
  ListScreens,
  ListSettingsPage,
  ListsPage,
  ListsSection,
  LISTS_PATH,
} from '@/features/lists';
import {
  CHILD_CARD_PATH,
  CHILD_DOCUMENT_PATH,
  CHILD_DOCUMENTS_PATH,
  CHILD_ILLNESS_DOCUMENT_PATH,
  CHILD_ILLNESS_DOCUMENTS_PATH,
  CHILD_ILLNESS_PATH,
  DocumentPage,
  DocumentsPage,
  IllnessPage,
  MedicalCardPage,
  MedicalCardRow,
  MEDICINES_SETTINGS_PATH,
  MedicinesPage,
  MY_CARD_PATH,
  MY_DOCUMENT_PATH,
  MY_DOCUMENTS_PATH,
  MY_ILLNESS_DOCUMENT_PATH,
  MY_ILLNESS_DOCUMENTS_PATH,
  MY_ILLNESS_PATH,
} from '@/features/medical';
import { PASSWORD_PATH, PasswordPage } from '@/features/members';
import { ANNOUNCEMENT_LIST_PATH, AnnouncementListPage } from '@/features/notifications';
import {
  RECIPE_EDIT_PATH,
  RECIPE_PATH,
  RecipeEditPage,
  RecipePage,
  RECIPES_PATH,
  RecipesPage,
} from '@/features/recipes';
import {
  FamilyPage,
  NotificationsPage,
  ProfilePage,
  SETTINGS_FAMILY_PATH,
  SETTINGS_NOTIFICATIONS_PATH,
  SETTINGS_PATH,
  SETTINGS_PROFILE_PATH,
  SettingsPage,
} from '@/features/settings';
import {
  GOAL_PATH,
  GOALS_AREAS_PATH,
  GOALS_HABITS_PATH,
  GOALS_PATH,
  GOALS_REVIEW_PATH,
  GOALS_REVIEWS_PATH,
  GoalPage,
  GoalsHubPage,
  HabitsPage,
  useGoalHome,
  LifeAreasPage,
  MonthlyReviewPage,
  ReviewsArchivePage,
} from '@/features/goals';
import { AppShell } from '@/shared/ui';
import { RecipeCovers, RecipesOnShoppingList } from './RecipesModule';
import { SaveRejectedToast } from './SaveRejectedToast';
import { ScreenErrorPage } from './ScreenErrorPage';
import { UnknownAddressPage } from './UnknownAddressPage';

export const routes: RouteObject[] = [
  {
    // The frame around every screen, and the one place that says a change was rejected.
    element: (
      <AppShell>
        <SaveRejectedToast />
      </AppShell>
    ),
    children: [
      {
        // Asks the server for the session once, then redirects: to /setup on a fresh install, to
        // /login (and back afterwards) when this device is logged out.
        // Beside every screen, each Recipe's cover is kept on the device (with the Module on), and
        // the Links' videos a Member asked for; pictures of posts that are gone are dropped.
        element: (
          <AuthGuard>
            <RecipeCovers />
            <DeletedListToast />
            <DeviceVideoKeeper />
            <PostPictureKeeper />
          </AuthGuard>
        ),
        errorElement: <ScreenErrorPage />,
        children: [
          { path: HOME_PATH, element: <HomePage /> },
          { path: LISTS_PATH, element: <ListsPage homePath={HOME_PATH} /> },
          {
            path: CHILD_PATH,
            element: (
              <ChildPage
                homePath={HOME_PATH}
                medical={MedicalCardRow}
                lessons={ChildCoursesSection}
                lists={ListsSection}
              />
            ),
          },
          { path: MY_CARD_PATH, element: <MedicalCardPage homePath={HOME_PATH} /> },
          { path: CHILD_CARD_PATH, element: <MedicalCardPage homePath={HOME_PATH} /> },
          { path: MY_ILLNESS_PATH, element: <IllnessPage homePath={HOME_PATH} /> },
          { path: CHILD_ILLNESS_PATH, element: <IllnessPage homePath={HOME_PATH} /> },
          { path: MY_DOCUMENTS_PATH, element: <DocumentsPage homePath={HOME_PATH} /> },
          { path: CHILD_DOCUMENTS_PATH, element: <DocumentsPage homePath={HOME_PATH} /> },
          { path: MY_DOCUMENT_PATH, element: <DocumentPage homePath={HOME_PATH} /> },
          { path: CHILD_DOCUMENT_PATH, element: <DocumentPage homePath={HOME_PATH} /> },
          { path: MY_ILLNESS_DOCUMENTS_PATH, element: <DocumentsPage homePath={HOME_PATH} /> },
          { path: CHILD_ILLNESS_DOCUMENTS_PATH, element: <DocumentsPage homePath={HOME_PATH} /> },
          { path: MY_ILLNESS_DOCUMENT_PATH, element: <DocumentPage homePath={HOME_PATH} /> },
          { path: CHILD_ILLNESS_DOCUMENT_PATH, element: <DocumentPage homePath={HOME_PATH} /> },
          { path: GOALS_PATH, element: <GoalsHubPage homePath={HOME_PATH} /> },
          { path: GOALS_AREAS_PATH, element: <LifeAreasPage homePath={HOME_PATH} /> },
          { path: GOALS_HABITS_PATH, element: <HabitsPage homePath={HOME_PATH} /> },
          { path: GOALS_REVIEWS_PATH, element: <ReviewsArchivePage homePath={HOME_PATH} /> },
          { path: GOALS_REVIEW_PATH, element: <MonthlyReviewPage homePath={HOME_PATH} /> },
          { path: GOAL_PATH, element: <GoalPage homePath={HOME_PATH} /> },
          { path: IDEAS_PATH, element: <IdeasPage homePath={HOME_PATH} /> },
          { path: IDEA_PATH, element: <IdeaPage /> },
          { path: LESSONS_PATH, element: <LessonsPage homePath={HOME_PATH} /> },
          { path: FINISHED_COURSES_PATH, element: <FinishedCoursesPage /> },
          { path: COURSE_PATH, element: <CoursePage /> },
          { path: LINKS_PATH, element: <LinksPage homePath={HOME_PATH} /> },
          { path: FOLDER_PATH, element: <FolderPage /> },
          { path: FOLDER_SETTINGS_PATH, element: <FolderSettingsPage /> },
          { path: LINK_PATH, element: <LinkPage /> },
          { path: LINK_READING_PATH, element: <LinkReadingPage /> },
          { path: RECIPES_PATH, element: <RecipesPage homePath={HOME_PATH} /> },
          { path: RECIPE_PATH, element: <RecipePage /> },
          { path: RECIPE_EDIT_PATH, element: <RecipeEditPage /> },
          { path: ANNOUNCEMENT_LIST_PATH, element: <AnnouncementListPage homePath={HOME_PATH} /> },
          {
            // A List's screens: their links pass on where the List was opened from.
            element: <ListScreens />,
            children: [
              {
                path: LIST_PATH,
                element: (
                  <ListPage
                    homePath={HOME_PATH}
                    useGoalHome={useGoalHome}
                    aboveShoppingList={RecipesOnShoppingList}
                  />
                ),
              },
              {
                path: LIST_SETTINGS_PATH,
                element: <ListSettingsPage homePath={HOME_PATH} useGoalHome={useGoalHome} />,
              },
              { path: LIST_CATEGORIES_PATH, element: <CategoriesPage homePath={HOME_PATH} /> },
              {
                path: LIST_ITEM_PATH,
                element: <ItemPage homePath={HOME_PATH} useGoalHome={useGoalHome} />,
              },
              {
                path: LIST_DONE_EARLIER_PATH,
                element: <DoneEarlierPage homePath={HOME_PATH} useGoalHome={useGoalHome} />,
              },
            ],
          },
          { path: '/setup', element: <SetupPage /> },
          { path: '/login', element: <LoginPage /> },
          { path: CONSENT_PATH, element: <ConsentPage /> },
          { path: RESET_PASSWORD_PATH, element: <ResetPasswordPage /> },
          { path: INVITE_PATH, element: <InvitePage /> },
          {
            path: SETTINGS_PATH,
            element: (
              <SettingsPage
                homePath={HOME_PATH}
                homeChoicesPath={HOME_CHOICES_PATH}
                useModuleOn={useModuleOn}
              />
            ),
          },
          { path: HOME_CHOICES_PATH, element: <HomeChoicesPage /> },
          { path: SETTINGS_PROFILE_PATH, element: <ProfilePage /> },
          { path: PASSWORD_PATH, element: <PasswordPage profilePath={SETTINGS_PROFILE_PATH} /> },
          { path: SETTINGS_NOTIFICATIONS_PATH, element: <NotificationsPage /> },
          {
            path: ASSISTANTS_SETTINGS_PATH,
            element: <AssistantsPage settingsPath={SETTINGS_PATH} />,
          },
          {
            path: SHORTCUT_SETTINGS_PATH,
            element: <ShortcutKeysPage settingsPath={SETTINGS_PATH} />,
          },
          {
            path: DEVICE_VIDEOS_PATH,
            element: <DeviceVideosPage settingsPath={SETTINGS_PATH} />,
          },
          { path: ACTIONS_PATH, element: <AssistantActionsPage /> },
          { path: SETTINGS_FAMILY_PATH, element: <FamilyPage /> },
          {
            path: CHILD_SETTINGS_PATH,
            element: <ChildSettingsPage familyPath={SETTINGS_FAMILY_PATH} />,
          },
          {
            path: CHILD_FIELDS_SETTINGS_PATH,
            element: <ChildFieldsPage familyPath={SETTINGS_FAMILY_PATH} />,
          },
          {
            path: MEDICINES_SETTINGS_PATH,
            element: <MedicinesPage settingsPath={SETTINGS_PATH} />,
          },
          // Any other address: maybe a screen of a newer version, which a push already opens.
          { path: '*', element: <UnknownAddressPage /> },
        ],
      },
    ],
  },
];
