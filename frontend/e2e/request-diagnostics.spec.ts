import { expect, test, type Page } from "@playwright/test";

const UUID = /^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i;
type Event = { requestId: string; eventId: string; errorCode: string; stage: string; path: string; durationMs?: number };

async function open(page: Page) {
    await page.goto("/auth");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByLabel("Телефон", { exact: true }).fill("89991234567");
}

test("server failure keeps the same UUID in the request, displayed error and diagnostic event", async ({ page }, info) => {
    let id = "";
    const events: Event[] = [];
    await page.route("**/api/diagnostics/client-events", route => {
        events.push(route.request().postDataJSON());
        return route.fulfill({ status: 204 });
    });
    await page.route("**/api/auth/entry", route => {
        id = route.request().headers()["x-request-id"];
        return route.fulfill({ status: 500, headers: { "X-Request-Id": id }, json: { code: "INTERNAL_ERROR", message: "Unexpected error" } });
    });
    await open(page);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByText(/Ошибка на сервере/)).toBeVisible();
    expect(id).toMatch(UUID);
    await expect(page.getByText(new RegExp(id))).toBeVisible();
    await expect.poll(() => events.length).toBe(1);
    expect(events[0]).toMatchObject({ requestId: id, errorCode: "API_SERVER_ERROR", stage: "phone_entry", path: "/api/auth/entry" });
    expect(JSON.stringify(events)).not.toContain("79991234567");
    await page.screenshot({ path: info.outputPath("server-failure.png"), fullPage: true });
});

test("network failure is not presented as an invalid password", async ({ page }) => {
    const events: Event[] = [];
    await page.route("**/api/diagnostics/client-events", route => {
        events.push(route.request().postDataJSON()); return route.fulfill({ status: 204 });
    });
    await page.route("**/api/auth/entry", route => route.abort("failed"));
    await open(page);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByText(/Не удалось связаться с сервером/)).toBeVisible();
    await expect(page.getByText("Не удалось войти. Проверьте данные.")).toHaveCount(0);
    await expect.poll(() => events.length).toBe(1);
    expect(events[0].errorCode).toBe("API_NETWORK_ERROR");
    await expect(page.getByText(new RegExp(events[0].requestId))).toBeVisible();
});

test("a real request timeout records duration and original UUID", async ({ page }) => {
    const events: Event[] = [];
    let id = "";
    await page.route("**/api/diagnostics/client-events", route => {
        events.push(route.request().postDataJSON()); return route.fulfill({ status: 204 });
    });
    await page.route("**/api/auth/entry", async route => {
        id = route.request().headers()["x-request-id"];
        await new Promise(resolve => setTimeout(resolve, 17_000));
        await route.fulfill({ json: { step: "PASSWORD" } }).catch(() => {});
    });
    await open(page);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByText(/Сервер не ответил вовремя/)).toBeVisible({ timeout: 20_000 });
    await expect.poll(() => events.length).toBe(1);
    expect(events[0]).toMatchObject({ requestId: id, errorCode: "API_TIMEOUT" });
    expect(events[0].durationMs).toBeGreaterThanOrEqual(14_000);
});

test("undelivered diagnostic survives reload and is acknowledged without a new event UUID", async ({ page }) => {
    let available = false;
    const events: Event[] = [];
    await page.route("**/api/diagnostics/client-events", route => {
        events.push(route.request().postDataJSON());
        return available ? route.fulfill({ status: 204 }) : route.abort("failed");
    });
    await page.route("**/api/auth/entry", route => route.abort("failed"));
    await open(page);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect.poll(() => events.length).toBe(1);
    const first = events[0];
    available = true;
    await page.reload();
    await expect.poll(() => events.length).toBe(2);
    expect(events[1].eventId).toBe(first.eventId);
    expect(events[1].requestId).toBe(first.requestId);
    await expect.poll(() => page.evaluate(() => JSON.parse(localStorage.getItem("round13.diagnostics.v1") ?? "[]").length)).toBe(0);
});

test("browser storage failure never prevents normal number entry", async ({ page }) => {
    await page.addInitScript(() => {
        const get = Storage.prototype.getItem, set = Storage.prototype.setItem;
        Storage.prototype.getItem = function(key) { if (key.startsWith("round13.diagnostics")) throw new Error("storage unavailable"); return get.call(this, key); };
        Storage.prototype.setItem = function(key, value) { if (key.startsWith("round13.diagnostics")) throw new Error("storage unavailable"); return set.call(this, key, value); };
    });
    await page.route("**/api/auth/entry", route => route.fulfill({ json: { step: "PASSWORD" } }));
    await open(page);
    await page.getByRole("button", { name: "Продолжить", exact: true }).click();
    await expect(page.getByLabel("Пароль", { exact: true })).toBeVisible();
});

test("uncaught browser error is redacted before leaving the browser", async ({ page }) => {
    const events: (Event & { message: string; stackTrace: string })[] = [];
    await page.route("**/api/diagnostics/client-events", route => {
        events.push(route.request().postDataJSON()); return route.fulfill({ status: 204 });
    });
    await open(page);
    await page.evaluate(() => { setTimeout(() => { throw new Error('password="not for logs" +79991234567 token=private'); }, 0); });
    await expect.poll(() => events.length).toBe(1);
    expect(events[0].errorCode).toBe("JAVASCRIPT_ERROR");
    expect(JSON.stringify(events)).not.toMatch(/not for logs|79991234567|token=private/);
    expect(events[0].stackTrace).toContain("Error:");
});
