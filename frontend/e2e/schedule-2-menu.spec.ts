import { expect, test, type Page } from "@playwright/test";
import { completedProfileIdentityFixture } from "../tests/fixtures/profileIdentity";

async function openHomeAs(page: Page, role: string, trainer = role === "COACH"): Promise<void> {
    await page.route("**/api/**", async (route) => {
        const pathname = new URL(route.request().url()).pathname;

        if (!pathname.startsWith("/api/")) {
            await route.continue();
            return;
        }

        if (pathname === "/api/schedule2/trainings" && role === "ATHLETE") {
            await route.fulfill({ status: 403, json: {} });
            return;
        }

        const body = pathname === "/api/account/me"
            ? {
                id: `${role.toLowerCase()}-user`,
                phone: "+79990000000",
                nickname: "Schedule Tester",
                role,
                trainer,
                status: "ACTIVE",
                avatarUrl: "https://example.test/avatar.png",
                gender: "MALE",
                profileCompleted: true,
                ...completedProfileIdentityFixture,
            }
            : pathname === "/api/events" || pathname === "/api/account/events"
                || pathname === "/api/schedule2/trainings" || pathname === "/api/schedule2/my-trainings"
                || pathname === "/api/trainer/access-requests" || pathname === "/api/trainer/students/schedule-roster"
                ? []
                : {};

        await route.fulfill({
            body: JSON.stringify(body),
            contentType: "application/json",
            status: 200,
        });
    });

    await page.addInitScript(() => {
        localStorage.setItem("accessToken", "schedule-2-test-token");
        localStorage.setItem("refreshToken", "schedule-2-test-refresh-token");

        const originalMatchMedia = window.matchMedia.bind(window);
        window.matchMedia = (query: string) => {
            if (query === "(prefers-reduced-motion: reduce)") {
                return {
                    addEventListener: () => undefined,
                    addListener: () => undefined,
                    dispatchEvent: () => false,
                    matches: true,
                    media: query,
                    onchange: null,
                    removeEventListener: () => undefined,
                    removeListener: () => undefined,
                };
            }

            return originalMatchMedia(query);
        };
    });

    await page.goto("/");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.waitForFunction(() => document.querySelector("header") !== null);
}

for (const role of ["COACH", "ADMIN"]) {
    test(`${role} opens Schedule 2.0 from the radial menu`, async ({ page }) => {
        await openHomeAs(page, role, true);

        await expect(page.getByRole("link", { name: "Расписание 2.0", exact: true })).toHaveCount(0);
        await expect(page.getByText("Тренерская", { exact: true })).toBeVisible();
        const segment = page.getByTestId("radial-menu-segment-2");
        await expect(segment).toBeVisible();
        // Click the label coordinates: the SVG path owns pointer events.
        const label = await page.getByText("Тренерская", { exact: true }).boundingBox();
        expect(label).not.toBeNull();
        await page.mouse.click(label!.x + label!.width / 2, label!.y + label!.height / 2);

        await expect(page).toHaveURL(/\/schedule-2$/);
        await expect(page.getByRole("heading", { name: "Тренерская" })).toBeVisible();
        await expect(page.getByText("На этот день тренировок нет")).toBeVisible();
        await expect(page.getByRole("button", { name: /заявки/i })).toHaveCount(0);
    });
}

test("a student sees their own training in the day, week and month without trainer controls", async ({ page }) => {
    await page.clock.setFixedTime(new Date("2026-11-18T12:00:00+03:00"));
    const trainerRequests: string[] = [];
    page.on("request", (request) => {
        const path = new URL(request.url()).pathname;
        if (path.startsWith("/api/schedule2/trainings") || path.startsWith("/api/trainer/")) {
            trainerRequests.push(path);
        }
    });
    await openHomeAs(page, "ATHLETE");
    await page.route("**/api/schedule2/my-trainings?*", (route) => route.fulfill({
        json: [{
            id: "student-training-1", title: "My group training", type: "GROUP",
            startTime: "2026-11-17T21:15:00Z", endTime: "2026-11-17T22:15:00Z",
            timezone: "Europe/Moscow", location: "Gym", trainerName: "Coach Name",
        }],
    }));

    const label = await page.getByText("Расписание", { exact: true }).boundingBox();
    expect(label).not.toBeNull();
    await page.mouse.click(label!.x + label!.width / 2, label!.y + label!.height / 2);
    await expect(page).toHaveURL(/\/schedule-2$/);

    const card = page.getByRole("article").filter({ hasText: "My group training" });
    await expect(card).toBeVisible();
    await expect(card).toContainText("00:15–01:15");
    await expect(card).toContainText("Тренер: Coach Name");
    await expect(card).toContainText("Gym");
    await expect(page.getByRole("button", { name: /My group training/ })).toHaveCount(0);
    await expect(page.getByRole("button", { name: /заявки/i })).toHaveCount(0);
    await expect(page.getByRole("alert")).toHaveCount(0);

    await page.getByRole("button", { name: "Неделя", exact: true }).click();
    await page.getByRole("button", { name: /18 нояб.*● 1/ }).click();
    await expect(card).toBeVisible();

    await page.getByRole("button", { name: "Месяц", exact: true }).click();
    await page.getByRole("button", { name: /^18\s*1$/ }).click();
    await expect(card).toBeVisible();
    expect(trainerRequests).toEqual([]);
});

test("a student without trainings sees a successful empty calendar", async ({ page }) => {
    await openHomeAs(page, "ATHLETE");
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();

    await expect(page.getByText("На этот день тренировок нет")).toBeVisible();
    await expect(page.getByRole("alert")).toHaveCount(0);
});

test("a loading failure is not displayed as an empty schedule", async ({ page }) => {
    await openHomeAs(page, "COACH");
    await page.route("**/api/schedule2/trainings?*", (route) =>
        route.fulfill({ status: 500, json: {} }));
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();

    await expect(page.getByRole("alert")).toHaveText("Не удалось загрузить расписание");
    await expect(page.getByText("На этот день тренировок нет")).toHaveCount(0);
});

test("profile confirmation requests use My students and the common review dialog", async ({ page }) => {
    await openHomeAs(page, "COACH");
    await page.route("**/api/trainer/access-requests", (route) => route.fulfill({
        json: [{ id: "request-1", surname: "Test", firstName: "Student", patronymic: "",
            phone: "+79990000001", purpose: "PROFILE_CONFIRMATION", status: "PENDING" }],
    }));
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();

    await page.getByRole("button", { name: /Мои ученики/ }).click();
    await page.getByRole("list", { name: "Заявки на подтверждение" }).getByRole("button", { name: /Test Student/ }).click();
    await expect(page.getByRole("dialog")).toContainText("Test Student");
    await expect(page.getByRole("dialog")).toContainText("+79990000001");
});

test("an administrator without the trainer flag sees Schedule, not the trainer room", async ({ page }) => {
    await openHomeAs(page, "ADMIN", false);
    await expect(page.getByText("Расписание", { exact: true })).toBeVisible();
    await expect(page.getByText("Тренерская", { exact: true })).toHaveCount(0);
    await page.goto("/schedule-2");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await expect(page.getByRole("heading", { name: "Расписание", exact: true })).toBeVisible();
    await expect(page.getByRole("button", { name: /Мои ученики|Создать тренировку/ })).toHaveCount(0);
});
