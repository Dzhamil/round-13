import { expect, test, type Page } from "@playwright/test";
import { completedProfileIdentityFixture } from "../tests/fixtures/profileIdentity";

const TOKENS = { accessToken: "web-access-token", refreshToken: "web-refresh-token" };

async function profileRoutes(page: Page, complete: boolean): Promise<void> {
    await page.route("**/api/account/me", route => route.fulfill({
        json: {
            id: "00000000-0000-0000-0000-000000000001", role: "ATHLETE",
            status: complete ? "ACTIVE" : "PROFILE_INCOMPLETE",
            phone: "+79393930920", nickname: "web-user",
            surname: complete ? completedProfileIdentityFixture.surname : null,
            firstName: complete ? completedProfileIdentityFixture.firstName : null,
            patronymic: complete ? completedProfileIdentityFixture.patronymic : null,
            profileCompleted: complete, profileVerificationRequired: !complete,
            profileMissingFields: complete ? [] : ["surname", "firstName", "patronymic"],
        },
    }));
    await page.route("**/api/events", route => route.fulfill({ json: [] }));
    await page.route("**/api/stats/me", route => route.fulfill({ json: {} }));
}

async function openLogin(page: Page): Promise<void> {
    await page.route("**/api/auth/entry", route => route.fulfill({ json: { step: "PASSWORD" } }));
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await expect(page.getByRole("heading", { name: "Вход в Round13" })).toBeVisible();
}

async function fillLogin(page: Page): Promise<void> {
    await page.getByLabel("Телефон").fill("89393930920");
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await page.getByLabel("Пароль").fill("web-password");
    await page.getByRole("button", { name: "Войти", exact: true }).click();
}

test("phone/password login stores tokens and opens the application", async ({ page }, testInfo) => {
    let logins = 0;
    await page.route("**/api/auth/login", async route => {
        logins += 1;
        expect(route.request().postDataJSON()).toEqual({ phone: "+79393930920", password: "web-password" });
        await route.fulfill({ json: TOKENS });
    });
    await profileRoutes(page, true);
    await openLogin(page);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: testInfo.outputPath("web-login.png"), fullPage: true });
    await fillLogin(page);
    await expect(page).toHaveURL(/\/$/);
    expect(logins).toBe(1);
    expect(await page.evaluate(() => ({
        accessToken: localStorage.getItem("accessToken"), refreshToken: localStorage.getItem("refreshToken"),
    }))).toEqual(TOKENS);
});

test("the phone can be edited directly without an extra change-number button", async ({ page }) => {
    await page.route("**/api/auth/login", route => {
        expect(route.request().postDataJSON()).toEqual({ phone: "+79991234567", password: "web-password" });
        return route.fulfill({ json: TOKENS });
    });
    await profileRoutes(page, true);
    await openLogin(page);
    await page.getByLabel("Телефон", { exact: true }).fill("89393930920");
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByRole("button", { name: "Другой номер", exact: true })).toHaveCount(0);
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByLabel("Пароль", { exact: true }).fill("web-password");
    await page.getByRole("button", { name: "Войти", exact: true }).click();
    await expect(page).toHaveURL(/\/$/);
});

test("login with an incomplete profile opens required profile completion", async ({ page }) => {
    await page.route("**/api/auth/login", route => route.fulfill({ json: TOKENS }));
    await profileRoutes(page, false);
    await openLogin(page);
    await fillLogin(page);
    await expect(page).toHaveURL(/\/profile\?verify=1$/);
});

test("wrong password remains on the form without refreshing tokens", async ({ page }) => {
    let logins = 0;
    let refreshes = 0;
    await page.route("**/api/auth/login", async route => {
        logins += 1;
        await route.fulfill({ status: 401, json: { code: "INVALID_CREDENTIALS", message: "Неверный логин или пароль" } });
    });
    await page.route("**/api/auth/refresh", async route => {
        refreshes += 1;
        await route.fulfill({ status: 401, json: {} });
    });
    await openLogin(page);
    await fillLogin(page);
    await expect(page.getByText("Неверный логин или пароль", { exact: true })).toBeVisible();
    await expect(page).toHaveURL(/\/auth$/);
    expect(logins).toBe(1);
    expect(refreshes).toBe(0);
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
});

test("incomplete phone is rejected before a login request", async ({ page }) => {
    let logins = 0;
    await page.route("**/api/auth/login", async route => {
        logins += 1;
        await route.fulfill({ status: 400, json: {} });
    });
    await openLogin(page);
    await page.getByLabel("Телефон").fill("8939");
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByText("Введите российский номер телефона полностью")).toBeVisible();
    expect(logins).toBe(0);
});

test("login continues when browser localStorage rejects token writes", async ({ page }) => {
    await page.addInitScript(() => {
        const originalSet = Storage.prototype.setItem;
        Storage.prototype.setItem = function(key: string, value: string): void {
            if (this === localStorage && ["accessToken", "refreshToken"].includes(key)) {
                throw new DOMException("Token storage unavailable", "QuotaExceededError");
            }
            originalSet.call(this, key, value);
        };
    });
    await page.route("**/api/auth/login", route => route.fulfill({ json: TOKENS }));
    await profileRoutes(page, true);
    await openLogin(page);
    await fillLogin(page);
    await expect(page).toHaveURL(/\/$/);
    expect(await page.evaluate(() => localStorage.getItem("accessToken"))).toBeNull();
    expect(await page.evaluate(() => sessionStorage.getItem("accessToken"))).toBe(TOKENS.accessToken);
});
