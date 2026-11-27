import { http } from "./http";

export type RegistrationView = {
    status: "OPEN" | "VERIFIED" | "COMPLETED" | "EXPIRED" | "CANCELLED";
    expiresAt: string;
    trainerDecisions: { trainerId: string; status: string }[];
};
export type RegistrationStarted = { capability: string; view: RegistrationView };
export type RegistrationSession = RegistrationStarted & { phone: string };
export type RegistrationTrainer = { id: string; name: string; rejected: boolean };
export type AccessReview = { id: string; surname: string; firstName: string; patronymic: string; phone: string; purpose?: string; status?: string };
export type TrainerDecision = { temporaryPassword?: string; expiresAt?: string };
export type RegistrationRequest = {
    phone: string; password: string; passwordConfirmation: string; surname: string; firstName: string; patronymic: string;
};
const headers = (token: string) => ({ headers: { "X-Registration-Token": token } });

export const register = (request: RegistrationRequest) => http.post<RegistrationStarted>("/auth/registration", request).then(r => r.data);
export const registrationStatus = (token: string) => http.get<RegistrationView>("/auth/registration", headers(token)).then(r => r.data);
export const registrationTrainers = (token: string) => http.get<RegistrationTrainer[]>("/auth/registration/trainers", headers(token)).then(r => r.data);
export const selectRegistrationTrainer = (token: string, trainerId: string) =>
    http.post<RegistrationView>("/auth/registration/trainer", { trainerId }, headers(token)).then(r => r.data);
export const incomingAccessRequests = () => http.get<AccessReview[]>("/trainer/access-requests").then(r => r.data);
export const reviewAccessRequest = (id: string, approve: boolean) =>
    http.post<TrainerDecision>(`/trainer/access-requests/${id}/review`, { approve }).then(r => r.data || {});

const key = "registrationSession";
export function storedRegistration(): RegistrationSession | null {
    try {
        const saved = JSON.parse(sessionStorage.getItem(key) ?? "null");
        return saved && typeof saved.capability === "string" && typeof saved.phone === "string" && saved.view ? saved : null;
    } catch { return null; }
}
export function storeRegistration(session: RegistrationSession | null): void {
    try {
        if (session) sessionStorage.setItem(key, JSON.stringify(session));
        else sessionStorage.removeItem(key);
    } catch { /* The open form retains its session when browser storage is unavailable. */ }
}
