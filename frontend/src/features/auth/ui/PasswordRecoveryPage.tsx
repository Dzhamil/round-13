import { useEffect, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import { Button } from "../../../shared/ui/Button";
import ErrorText from "../../../shared/ui/ErrorText";
import { formatRussianPhone, normalizeRussianPhone } from "../../../shared/lib/phone";
import { recoveryTrainers, requestPasswordRecovery, completePasswordRecovery } from "../../../shared/api/passwordRecovery.api";
import type { RegistrationTrainer } from "../../../shared/api/registration.api";

const input = { width: "100%", boxSizing: "border-box" as const, padding: 12, borderRadius: 8, fontSize: 16 };
export function PasswordRecoveryPage({ initialPhone, onBack, onComplete }: {
    initialPhone: string; onBack: () => void; onComplete: (phone: string) => void;
}) {
    const [phone, setPhone] = useState(initialPhone);
    const [trainers, setTrainers] = useState<RegistrationTrainer[]>([]);
    const [trainer, setTrainer] = useState("");
    const [redeem, setRedeem] = useState(false);
    const [sent, setSent] = useState(false);
    const [secret, setSecret] = useState("");
    const [password, setPassword] = useState("");
    const [confirmation, setConfirmation] = useState("");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    useEffect(() => {
        let active = true;
        recoveryTrainers().then(items => { if (active) setTrainers(items); })
            .catch(() => { if (active) setError("Не удалось загрузить тренеров"); });
        return () => { active = false; };
    }, []);

    async function submit(event: FormEvent) {
        event.preventDefault();
        const number = normalizeRussianPhone(phone);
        if (!number) { setError("Введите российский номер телефона полностью"); return; }
        if (redeem && password !== confirmation) { setError("Пароли не совпадают"); return; }
        setBusy(true); setError("");
        try {
            if (redeem) {
                await completePasswordRecovery({ phone: number, temporaryPassword: secret, password, passwordConfirmation: confirmation });
                onComplete(number);
            } else {
                await requestPasswordRecovery(number, trainer);
                setSent(true); setRedeem(true);
            }
        } catch (cause) {
            setError(isAxiosError(cause) ? cause.response?.data?.message ?? "Не удалось выполнить запрос. Попробуйте снова."
                : "Не удалось выполнить запрос. Попробуйте снова.");
        } finally { setBusy(false); }
    }

    return <section style={{ display: "grid", gap: 12 }}>
        <h2 style={{ margin: 0, fontSize: 20 }}>Восстановление пароля</h2>
        {sent && <p role="status">Если номер связан с аккаунтом и выбранным тренером, ему отправлена заявка на восстановление.</p>}
        <form onSubmit={event => void submit(event)} style={{ display: "grid", gap: 12 }}>
            <label>Телефон<input required type="tel" autoComplete="tel" disabled={busy} value={phone}
                onChange={event => setPhone(formatRussianPhone(event.target.value))} style={input} /></label>
            {!redeem ? <label>Ваш тренер<select aria-label="Ваш тренер" required value={trainer} disabled={busy}
                onChange={event => setTrainer(event.target.value)} style={input}>
                <option value="">Выберите тренера</option>
                {trainers.map(person => <option key={person.id} value={person.id}>{person.name}</option>)}
            </select></label> : <>
                <label>Временный пароль<input required type="password" autoComplete="one-time-code" maxLength={64}
                    value={secret} disabled={busy} onChange={event => setSecret(event.target.value)} style={input} /></label>
                <label>Новый пароль<input required type="password" autoComplete="new-password" minLength={8}
                    value={password} disabled={busy} onChange={event => setPassword(event.target.value)} style={input} /></label>
                <label>Повторите новый пароль<input required type="password" autoComplete="new-password"
                    value={confirmation} disabled={busy} onChange={event => setConfirmation(event.target.value)} style={input} /></label>
            </>}
            <Button type="submit" disabled={busy || (!redeem && !trainer)}>
                {busy ? "Подождите..." : redeem ? "Сохранить новый пароль" : "Отправить заявку"}
            </Button>
        </form>
        {!redeem && <button type="button" disabled={busy} onClick={() => { setRedeem(true); setError(""); }} style={{ padding: 10 }}>
            У меня есть временный пароль
        </button>}
        {redeem && <button type="button" disabled={busy} onClick={() => { setRedeem(false); setSent(false); setError(""); }} style={{ padding: 10 }}>
            Запросить временный пароль
        </button>}
        {error && <ErrorText message={error} />}
        <button type="button" disabled={busy} onClick={onBack} style={{ padding: 10 }}>Вернуться ко входу</button>
    </section>;
}
