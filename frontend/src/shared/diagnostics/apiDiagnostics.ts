import { isAxiosError } from "axios";
import { newRequestId, reportDiagnostic } from "./clientDiagnostics";

export function apiErrorMessage(cause: unknown, fallback: string): string {
    if (!isAxiosError(cause)) {
        const id = reportDiagnostic({ errorCode: "CLIENT_ACTION_ERROR", stage: "auth_form",
            message: cause instanceof Error ? cause.message : "Unexpected client failure",
            stackTrace: cause instanceof Error ? cause.stack : undefined }, cause);
        return `${fallback} Код обращения: ${id}`;
    }
    const id = String(cause.response?.headers?.["x-request-id"] ?? cause.config?.headers?.["X-Request-Id"] ?? newRequestId());
    if (cause.code === "ECONNABORTED" || cause.code === "ETIMEDOUT") {
        return `Сервер не ответил вовремя. Повторите попытку. Код обращения: ${id}`;
    }
    if (!cause.response) return `Не удалось связаться с сервером. Повторите попытку. Код обращения: ${id}`;
    if (cause.response.status >= 500) return `Ошибка на сервере. Повторите попытку позже. Код обращения: ${id}`;
    return typeof cause.response.data?.message === "string" ? cause.response.data.message : fallback;
}
