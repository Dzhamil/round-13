import axios, { type AxiosInstance } from "axios";
import { newRequestId, reportDiagnostic, REQUEST_ID_HEADER } from "./clientDiagnostics";

declare module "axios" {
    interface AxiosRequestConfig { diagnosticStartedAt?: number; diagnosticStage?: string; }
}

export function instrumentAxios(client: AxiosInstance, defaultStage = "api_request"): void {
    client.interceptors.request.use(config => {
        config.headers.set(REQUEST_ID_HEADER, newRequestId());
        config.diagnosticStartedAt = performance.now();
        config.diagnosticStage = config.url === "/auth/entry" ? "phone_entry"
            : config.url === "/auth/login" ? "password_login" : defaultStage;
        return config;
    });
    client.interceptors.response.use(response => response, error => {
        if (axios.isAxiosError(error) && !axios.isCancel(error) && (!error.response || error.response.status >= 500)) {
            const request = error.config;
            reportDiagnostic({
                requestId: String(error.response?.headers?.["x-request-id"] ?? request?.headers?.get(REQUEST_ID_HEADER) ?? newRequestId()),
                errorCode: error.code === "ECONNABORTED" || error.code === "ETIMEDOUT" ? "API_TIMEOUT"
                    : error.response ? "API_SERVER_ERROR" : "API_NETWORK_ERROR",
                stage: request?.diagnosticStage ?? defaultStage, path: (request?.baseURL ?? "") + (request?.url ?? ""),
                method: request?.method?.toUpperCase(), httpStatus: error.response?.status,
                durationMs: Math.max(0, Math.round(performance.now() - (request?.diagnosticStartedAt ?? performance.now()))),
                message: error.message, stackTrace: error.stack,
            }, error);
        }
        return Promise.reject(error);
    });
}
