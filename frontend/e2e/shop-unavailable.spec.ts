import { expect, test } from "@playwright/test";
import { authAs } from "../tests/e2e/support/auth";
import { installMockApi } from "../tests/e2e/support/mockApi";

test("shop click opens only the temporary message and does not load products", async ({ page }, info) => {
    await authAs(page, "coach");
    await installMockApi(page, { role: "coach", meOverrides: { trainer: true } });
    const productRequests: string[] = [];
    page.on("request", request => {
        if (new URL(request.url()).pathname.startsWith("/api/shop")) productRequests.push(request.url());
    });
    await page.goto("/");
    await page.getByRole("button", { name: "Пропустить заставку" }).click();
    await page.getByTestId("radial-menu-segment-3").click();
    await expect(page).toHaveURL(/\/shop$/);
    await expect(page.getByRole("status")).toHaveText("Ещё в разработке");
    expect(productRequests).toEqual([]);
    await page.screenshot({ path: info.outputPath("shop-unavailable.png"), fullPage: true });
});
