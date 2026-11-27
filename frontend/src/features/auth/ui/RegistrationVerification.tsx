import { useCallback, useEffect, useState } from "react";
import { isAxiosError } from "axios";
import { Button } from "../../../shared/ui/Button";
import ErrorText from "../../../shared/ui/ErrorText";
import { registrationStatus, registrationTrainers, selectRegistrationTrainer,
    type RegistrationSession, type RegistrationTrainer } from "../../../shared/api/registration.api";

export function RegistrationVerification({ session, onApproved, onBack }: {
    session: RegistrationSession; onApproved: () => Promise<void>; onBack: () => void;
}) {
    const [view, setView] = useState(session.view);
    const [trainers, setTrainers] = useState<RegistrationTrainer[]>([]);
    const [showTrainers, setShowTrainers] = useState(session.view.trainerDecisions.length > 0);
    const [selected, setSelected] = useState("");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const pending = view.trainerDecisions.find(item => item.status === "PENDING");
    const completed = view.status === "COMPLETED";
    const rejected = !pending && view.trainerDecisions.some(item => item.status === "REJECTED");
    const decisionsKey = JSON.stringify(view.trainerDecisions);

    const refresh = useCallback(async () => {
        try {
            setView(await registrationStatus(session.capability));
            setError("");
        } catch (cause) {
            setError(isAxiosError(cause) ? cause.response?.data?.message ?? "Не удалось проверить заявку" : "Не удалось проверить заявку");
        }
    }, [session.capability]);
    useEffect(() => {
        if (completed) return;
        void refresh();
        const interval = window.setInterval(() => { if (document.visibilityState === "visible") void refresh(); }, 5000);
        return () => window.clearInterval(interval);
    }, [completed, refresh]);
    useEffect(() => {
        if (!showTrainers || completed) return;
        let active = true;
        registrationTrainers(session.capability).then(items => { if (active) setTrainers(items); })
            .catch(() => { if (active) setError("Не удалось загрузить тренеров"); });
        return () => { active = false; };
    }, [showTrainers, completed, decisionsKey, session.capability]);

    async function select(): Promise<void> {
        if (!selected) return;
        setBusy(true); setError("");
        try { setView(await selectRegistrationTrainer(session.capability, selected)); }
        catch (cause) { setError(isAxiosError(cause) ? cause.response?.data?.message ?? "Не удалось отправить заявку" : "Не удалось отправить заявку"); }
        finally { setBusy(false); }
    }

    return <section style={{ display: "grid", gap: 12 }}>
        <h2 style={{ margin: 0, fontSize: 20 }}>Подтверждение аккаунта</h2>
        {completed ? <>
            <p role="status" style={{ color: "#8fdfa8" }}>Аккаунт подтверждён</p>
            <Button disabled={busy} onClick={async () => {
                setBusy(true);
                try { await onApproved(); }
                catch { setError("Не удалось войти. Вернитесь ко входу и введите свой пароль."); }
                finally { setBusy(false); }
            }}>Войти</Button>
        </> : <>
            {pending && <p role="status">Ожидаем подтверждения тренера</p>}
            {rejected && <p role="status">Тренер отклонил заявку. Выберите другого тренера.</p>}
            <div style={{ display: "grid", gridTemplateColumns: "repeat(2, minmax(0, 1fr))", gap: 8 }}>
                <Button onClick={() => window.alert("Данная функция будет реализована позже.")}>По SMS</Button>
                <Button onClick={() => setShowTrainers(true)}>Через тренера</Button>
            </div>
            {showTrainers && <>
                <fieldset style={{ margin: 0, padding: 12, border: "1px solid #777", borderRadius: 8 }}>
                    <legend>Выберите тренера</legend>
                    {trainers.length === 0 && <p>Тренеров пока нет</p>}
                    {trainers.map(trainer => <label key={trainer.id} style={{ display: "flex", gap: 10, padding: "10px 0", alignItems: "center", overflowWrap: "anywhere" }}>
                        <input type="radio" name="trainer" value={trainer.id} checked={selected === trainer.id}
                            disabled={busy || trainer.rejected} onChange={() => setSelected(trainer.id)} />
                        <span>{trainer.name}{trainer.rejected && <small style={{ display: "block", color: "#ff9696" }}>Отказал в подтверждении</small>}</span>
                    </label>)}
                </fieldset>
                <Button disabled={busy || !selected || trainers.some(t => t.id === selected && t.rejected)} onClick={() => void select()}>OK</Button>
            </>}
            <button type="button" onClick={() => void refresh()} style={{ padding: 10 }}>Проверить статус</button>
        </>}
        {error && <ErrorText message={error} />}
        <button type="button" onClick={onBack} disabled={busy} style={{ padding: 10 }}>Вернуться ко входу</button>
    </section>;
}
