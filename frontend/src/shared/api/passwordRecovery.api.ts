import { http } from "./http";
import type { RegistrationTrainer } from "./registration.api";

export const recoveryTrainers = () => http.get<RegistrationTrainer[]>("/auth/password-recovery/trainers").then(r => r.data);
export const requestPasswordRecovery = (phone: string, trainerId: string) =>
    http.post("/auth/password-recovery", { phone, trainerId });
export const completePasswordRecovery = (request: {
    phone: string; temporaryPassword: string; password: string; passwordConfirmation: string;
}) => http.post("/auth/password-recovery/complete", request);
