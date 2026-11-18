// frontend/src/app/router.tsx
import type { ReactNode } from "react";
import type { MeResponse } from "../shared/api/account.api";
import { hasCoachRole } from "../shared/lib/roles";
import { createBrowserRouter, Navigate, useLocation } from "react-router-dom";
import { AuthGuard } from "./AuthGuard";
import { AppShell } from "./AppShell";
import type { AppShellAppearance, AppShellContentVariant } from "./AppShell";
import { AuthPage } from "../features/auth/ui/AuthPage";
import { HomePage } from "../pages/home/HomePage";
import { SchedulePage } from "../pages/schedule/SchedulePage";
import { Schedule2Page } from "../pages/schedule2/Schedule2Page";
import { ShopPage } from "../pages/shop/ui/pages/ShopPage/ShopPage";
import {
    ProfileBoxerPotentialCharacteristicPage,
    ProfileBoxerPotentialTestPage,
    ProfilePage,
    UserProfilePage,
} from "../pages/profile/ui";
import { RulesPage } from "../pages/rules/RulesPage";
import { AdminRulesPage } from "../pages/rules/admin";
import {
    AboutContactsPage,
    AboutNewcomersPage,
    AboutOverviewPage,
    AboutPage,
    AboutRulesPage,
} from "../pages/about/AboutPage";
import { ShopItemPage } from "../pages/shop/ui/pages/ShopItemPage/ShopItemPage";
import { ShopCategoryPage } from "../pages/shop/ui/pages/ShopCategoryPage/ShopCategoryPage";
import AdminLoginPageContainer from "../pages/adminpanel/auth/ui/pages/AdminLoginPage.container";
import AdminUsersPageContainer from "../pages/adminpanel/users/ui/pages/AdminUsersPage.container";
import AdminErrorJournalPageContainer from "../pages/adminpanel/errorjournal/ui/pages/AdminErrorJournalPage.container";
import { AdminGoogleSheetsPage } from "../pages/adminpanel/sheets/AdminGoogleSheetsPage";
import { PanelAdminLayout } from "../pages/adminpanel/shared/ui/components/PanelAdminLayout/PanelAdminLayout";
import AdminGuard from "../pages/adminpanel/shared/ui/AdminGuard/AdminGuard";
import { ClubMembersPage } from "../pages/members/ui/pages/ClubMembersPage";

type PrivateShellProps = {
    shellTitle?: string;
    contentVariant?: AppShellContentVariant;
    appearance?: AppShellAppearance;
    backgroundImage?: string;
    resolveBackgroundImage?: (pathname: string, search: string) => string;
    children: ReactNode | ((me: MeResponse) => ReactNode);
};

function PrivateShell({
    shellTitle,
    contentVariant,
    appearance,
    backgroundImage,
    resolveBackgroundImage,
    children,
}: PrivateShellProps) {
    const location = useLocation();
    const resolvedBackgroundImage = resolveBackgroundImage
        ? resolveBackgroundImage(location.pathname, location.search)
        : backgroundImage;

    return (
        <AuthGuard>
            {(me) => (
                <AppShell
                    title={shellTitle}
                    contentVariant={contentVariant}
                    appearance={appearance}
                    backgroundImage={resolvedBackgroundImage}
                >
                    {typeof children === "function" ? children(me) : children}
                </AppShell>
            )}
        </AuthGuard>
    );
}

export const router = createBrowserRouter([
    {
        path: "/auth",
        element: <AuthPage />,
    },
    {
        path: "/",
        element: (
            <PrivateShell contentVariant="fullBleed" appearance="home">
                <HomePage />
            </PrivateShell>
        ),
    },
    {
        path: "/schedule",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Афиша" backgroundImage="/images/page-backgrounds/events.png">
                <SchedulePage />
            </PrivateShell>
        ),
    },
    {
        path: "/schedule-2",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Расписание 2.0" backgroundImage="/images/page-backgrounds/schedule-2.png">
                {(me) => <Schedule2Page canManageAttendance={hasCoachRole(me)} />}
            </PrivateShell>
        ),
    },
    {
        path: "/shop",
        handle: { backTo: "/" },
        element: (
            <PrivateShell
                shellTitle="Магазин"
                resolveBackgroundImage={(_pathname, search) => {
                    const tab = new URLSearchParams(search).get("tab");
                    if (tab === "merch") return "/images/page-backgrounds/merch.png";
                    if (tab === "requests" || tab === "history") return "/images/page-backgrounds/requests.png";
                    return "/images/page-backgrounds/shop.png";
                }}
            >
                <ShopPage />
            </PrivateShell>
        ),
    },
    {
        path: "/members",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Участники" backgroundImage="/images/page-backgrounds/members.png">
                <ClubMembersPage />
            </PrivateShell>
        ),
    },
    {
        path: "/profile",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Профиль" backgroundImage="/images/page-backgrounds/profile.png">
                <ProfilePage />
            </PrivateShell>
        ),
    },
    {
        path: "/profile/boxer-potential/:characteristicKey",
        handle: { backTo: "/profile" },
        element: (
            <PrivateShell shellTitle="Профиль" backgroundImage="/images/page-backgrounds/boxer-potential.png">
                <ProfileBoxerPotentialCharacteristicPage />
            </PrivateShell>
        ),
    },
    {
        path: "/profile/boxer-potential/tests/:testKey",
        handle: { backTo: "/profile" },
        element: (
            <PrivateShell shellTitle="Профиль" backgroundImage="/images/page-backgrounds/boxer-potential.png">
                <ProfileBoxerPotentialTestPage />
            </PrivateShell>
        ),
    },
    {
        path: "/profile/:id",
        handle: { backTo: "/members" },
        element: (
            <PrivateShell shellTitle="Профиль" backgroundImage="/images/page-backgrounds/rating-achievements.png">
                <UserProfilePage />
            </PrivateShell>
        ),
    },
    {
        path: "/rules",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Правила">
                <RulesPage />
            </PrivateShell>
        ),
    },
    {
        path: "/admin/rules",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="Админ · Правила">
                <AdminRulesPage />
            </PrivateShell>
        ),
    },
    {
        path: "/about",
        handle: { backTo: "/" },
        element: (
            <PrivateShell shellTitle="О нас" backgroundImage="/images/page-backgrounds/about.png">
                <AboutPage />
            </PrivateShell>
        ),
        children: [
            {
                index: true,
                handle: { backTo: "/" },
                element: <AboutOverviewPage />,
            },
            {
                path: "rules",
                handle: { backTo: "/" },
                element: <AboutRulesPage />,
            },
            {
                path: "contacts",
                handle: { backTo: "/" },
                element: <AboutContactsPage />,
            },
            {
                path: "newcomers",
                handle: { backTo: "/" },
                element: <AboutNewcomersPage />,
            },
        ],
    },
    {
        path: "/shop/:code",
        handle: { backTo: "/shop" },
        element: (
            <PrivateShell shellTitle="Магазин" backgroundImage="/images/page-backgrounds/shop.png">
                <ShopItemPage />
            </PrivateShell>
        ),
    },
    {
        path: "/shop/category/:categoryId",
        handle: { backTo: "/shop" },
        element: (
            <PrivateShell shellTitle="Магазин" backgroundImage="/images/page-backgrounds/merch.png">
                <ShopCategoryPage />
            </PrivateShell>
        ),
    },
    {
        path: "/admin",
        element: <AdminLoginPageContainer />,
    },
    {
        path: "/panel",
        element: <AdminLoginPageContainer />,
    },
    {
        path: "/admin/login",
        element: <AdminLoginPageContainer />,
    },
    {
        element: <AdminGuard><PanelAdminLayout /></AdminGuard>,
        children: [
            { path: "/admin/users", element: <AdminUsersPageContainer /> },
            { path: "/admin/google-sheets", element: <AdminGoogleSheetsPage /> },
            { path: "/admin/error-journal", element: <AdminErrorJournalPageContainer /> },
        ],
    },
    {
        path: "*",
        element: <Navigate to="/" replace />,
    },
]);
