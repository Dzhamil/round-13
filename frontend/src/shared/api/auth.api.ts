import { http } from "./http";
import type { AuthTokens } from "../lib/tokens";
import type { RegistrationStarted } from "./registration.api";

export type AuthTokensResponse = AuthTokens | { registration: RegistrationStarted };

export type LoginRequest = {
    phone: string;
    password: string;
};

export function phoneEntry(phone: string): Promise<{ step: "PASSWORD" | "FIRST_PASSWORD" | "REGISTER" }> {
    return http.post("/auth/entry", { phone }).then(response => response.data);
}

/** Browser login accepts a phone number and password. */
export function login(request: LoginRequest): Promise<AuthTokensResponse> {
    return http.post<AuthTokensResponse>("/auth/login", request).then((response) => response.data);
}

export function setFirstPassword(request: LoginRequest & { passwordConfirmation: string }): Promise<void> {
    return http.post("/auth/first-password", request).then(() => undefined);
}
