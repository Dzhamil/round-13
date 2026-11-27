import { expect, test, type Page } from "@playwright/test";
import { completedProfileIdentityFixture } from "../tests/fixtures/profileIdentity";

const tokens = { accessToken: "existing-account-access", refreshToken: "existing-account-refresh" };

async function openSetup(page: Page): Promise<void> {
    await page.route("**/api/auth/entry", route => route.fulfill({ json: { step: "FIRST_PASSWORD" } }));
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await page.getByLabel("Пароль", { exact: true }).fill("First-password-123");
    await page.getByLabel("Подтвердите пароль", { exact: true }).fill("First-password-123");
}

for (const complete of [true, false]) {
    test(`first-password setup logs in the existing account with complete profile=${complete}`, async ({ page }) => {
        const requests: string[] = [];
        await page.route("**/api/auth/first-password", route => {
            requests.push("setup");
            expect(route.request().headers().authorization).toBeUndefined();
            expect(route.request().postDataJSON()).toEqual({
                phone: "+79991234567", password: "First-password-123", passwordConfirmation: "First-password-123",
            });
            return route.fulfill({ status: 204 });
        });
        await page.route("**/api/auth/login", route => {
            requests.push("login");
            expect(route.request().postDataJSON()).toEqual({ phone: "+79991234567", password: "First-password-123" });
            return route.fulfill({ json: tokens });
        });
        await page.route("**/api/account/me", route => route.fulfill({ json: {
            id: "existing-user-id", role: "ADMIN", trainer: true, phone: "+79991234567", nickname: "existing-user",
            status: complete ? "ACTIVE" : "PROFILE_INCOMPLETE", profileCompleted: complete,
            profileVerificationRequired: !complete, profileMissingFields: complete ? [] : ["surname", "firstName", "patronymic"],
            surname: complete ? completedProfileIdentityFixture.surname : null,
            firstName: complete ? completedProfileIdentityFixture.firstName : null,
            patronymic: complete ? completedProfileIdentityFixture.patronymic : null,
        } }));
        await page.route("**/api/events", route => route.fulfill({ json: [] }));
        await page.route("**/api/stats/me", route => route.fulfill({ json: {} }));
        await openSetup(page);
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        await page.getByRole("button", { name: "Сохранить и войти", exact: true }).click();
        await expect(page).toHaveURL(complete ? /\/$/ : /\/profile\?verify=1$/);
        expect(requests).toEqual(["setup", "login"]);
        expect(await page.evaluate(() => ({ accessToken: localStorage.getItem("accessToken"),
            refreshToken: localStorage.getItem("refreshToken") }))).toEqual(tokens);
    });
}

test("mismatched passwords stay on the form without sending a request", async ({ page }) => {
    let setups = 0;
    await page.route("**/api/auth/first-password", route => { setups++; return route.fulfill({ status: 204 }); });
    await openSetup(page);
    await page.getByLabel("Подтвердите пароль", { exact: true }).fill("Other-password-123");
    await page.getByRole("button", { name: "Сохранить и войти", exact: true }).click();
    await expect(page.getByText("Пароли не совпадают", { exact: true })).toBeVisible();
    expect(setups).toBe(0);
});

test("an already configured password is not replaced and setup does not trigger login or refresh", async ({ page }) => {
    let otherRequests = 0;
    await page.route("**/api/auth/first-password", route => route.fulfill({ status: 409,
        json: { code: "PASSWORD_ALREADY_SET", message: "Пароль уже установлен. Войдите с существующим паролем." } }));
    await page.route(/\/api\/auth\/(login|refresh)$/, route => { otherRequests++; return route.fulfill({ status: 401 }); });
    await openSetup(page);
    await page.getByRole("button", { name: "Сохранить и войти", exact: true }).click();
    await expect(page.getByText("Пароль уже установлен. Войдите с существующим паролем.", { exact: true })).toBeVisible();
    expect(otherRequests).toBe(0);
    await page.getByRole("button", { name: "Вернуться ко входу", exact: true }).click();
    await expect(page.getByRole("heading", { name: "Вход в Round13", exact: true })).toBeVisible();
});
