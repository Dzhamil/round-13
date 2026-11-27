import { AttendanceDeliveryStatus } from "./AttendanceDeliveryStatus";
import { useState } from "react";
import { isAxiosError } from "axios";
import { loadTraining, saveAttendance, type TrainingDetail } from "./schedule2.api";
import styles from "./Schedule2Page.module.css";
import { priceLabel } from "./trainingCreation";
import { usePageBack } from "../../shared/lib/PageBackAction";

type Props = {
    detail: TrainingDetail;
    onBack: () => void;
};
const typeNames: Record<string, string> = { GROUP: "Групповая", PERSONAL: "Персональная", OPEN: "Открытая" };
const time = (value: string) => new Date(value).toLocaleTimeString("ru", { hour: "2-digit", minute: "2-digit", timeZone: "Europe/Moscow" });
type Marks = { present: boolean; paid: boolean };
const marksDraft = (value: TrainingDetail): Record<string, Marks> => Object.fromEntries(
    value.participants.map(person => [person.participationId, { present: person.attendanceStatus === "PRESENT", paid: person.paid }]));

export function TrainingDetails({ detail, onBack }: Props) {
    const [saved, setSaved] = useState(detail);
    const [draft, setDraft] = useState(() => marksDraft(detail));
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [conflict, setConflict] = useState(false);
    const [confirmed, setConfirmed] = useState(false);
    usePageBack(onBack, busy);
    const training = saved.training;
    const dirty = saved.participants.some(person => draft[person.participationId].present !== (person.attendanceStatus === "PRESENT")
        || draft[person.participationId].paid !== person.paid);
    const canSave = saved.participants.length > 0 && (dirty || training.attendanceSheetSyncStatus === "NEW");
    const pending = training.sheetProjectionPending || training.attendanceSheetSyncStatus === "NOT_SYNCED";
    const price = priceLabel(training.pricePerPersonKopecks);

    function apply(value: TrainingDetail) {
        setSaved(value); setDraft(marksDraft(value)); setError(""); setConflict(false);
    }

    function toggle(id: string, field: keyof Marks, checked: boolean) {
        setDraft(current => ({ ...current, [id]: { ...current[id], [field]: checked } }));
        setConfirmed(false);
    }

    function toggleAll(field: keyof Marks, checked: boolean) {
        setDraft(current => Object.fromEntries(Object.entries(current)
            .map(([id, marks]) => [id, { ...marks, [field]: checked }])));
        setConfirmed(false);
    }

    async function save() {
        if (busy || !canSave || conflict) return;
        setBusy(true); setError(""); setConfirmed(false);
        try {
            apply(await saveAttendance(training.id, { participants: saved.participants.map(person => ({
                participationId: person.participationId, status: draft[person.participationId].present ? "PRESENT" : "ABSENT",
                paid: draft[person.participationId].paid,
                comment: person.comment, version: person.version,
            })) }));
            setConfirmed(true);
        } catch (cause) {
            const outdated = isAxiosError(cause) && cause.response?.status === 409;
            setConflict(outdated);
            setError(outdated ? "Отметки уже изменены. Обновите данные перед редактированием."
                : "Не удалось подтвердить сохранение. Попробуйте снова или обновите данные.");
        } finally { setBusy(false); }
    }

    async function reload() {
        setBusy(true); setConfirmed(false);
        try { apply(await loadTraining(training.id)); }
        catch { setError("Не удалось обновить данные. Попробуйте ещё раз."); }
        finally { setBusy(false); }
    }

    return <section className={styles.page}>
        <div className={styles.meta}>
            <h1>{training.title}</h1>
            <p>{new Date(training.startTime).toLocaleDateString("ru", { timeZone: "Europe/Moscow" })} · {time(training.startTime)}–{time(training.endTime)}</p>
            <p>{typeNames[training.type] ?? training.type} · {training.location || "Место не указано"} · {training.trainerName}</p>
            <p>{training.participantsCount} участников</p>
            {price && <p>{price}</p>}
        </div>
        {!dirty && <AttendanceDeliveryStatus status={pending ? "NOT_SYNCED" : training.attendanceSheetSyncStatus}/>}
        <h2>Посещаемость</h2>
        <table className={styles.marks}>
            <thead><tr><th scope="col">Ученик</th><th scope="col">Оплатил</th><th scope="col">Посетил</th></tr></thead>
            <tbody>
                <tr className={styles.bulkMarks}>
                    <th scope="row">Все</th>
                    {(["paid", "present"] as const).map(field => {
                        const values = saved.participants.map(person => draft[person.participationId][field]);
                        const all = values.length > 0 && values.every(Boolean);
                        const mixed = !all && values.some(Boolean);
                        return <td key={field}><label className={`${styles.attendanceToggle} ${field === "paid" ? styles.paymentToggle : ""}`}>
                            <input type="checkbox" aria-label={field === "paid" ? "Оплатил: все" : "Посетил: все"}
                                checked={all} ref={input => { if (input) input.indeterminate = mixed; }}
                                disabled={busy || conflict || values.length === 0}
                                onChange={event => toggleAll(field, event.target.checked)} />
                        </label></td>;
                    })}
                </tr>
                {saved.participants.map(participant => <tr key={participant.participationId}>
                <th scope="row">{participant.studentName}</th>
                <td><label className={`${styles.attendanceToggle} ${styles.paymentToggle}`}>
                    <input type="checkbox" aria-label={`Оплатил: ${participant.studentName}`}
                        checked={draft[participant.participationId].paid} disabled={busy || conflict}
                        onChange={event => toggle(participant.participationId, "paid", event.target.checked)} />
                </label></td>
                <td><label className={styles.attendanceToggle}>
                    <input type="checkbox" aria-label={`Посетил: ${participant.studentName}`}
                        checked={draft[participant.participationId].present} disabled={busy || conflict}
                        onChange={event => toggle(participant.participationId, "present", event.target.checked)} />
                </label></td>
            </tr>)}</tbody>
        </table>
        {error && <p role="alert" className={styles.error}>{error}</p>}
        <div className={styles.attendanceActions}>
            <button type="button" className={styles.command} disabled={busy || !canSave || conflict} onClick={() => void save()}>
                {busy ? "Подождите…" : "Сохранить"}
            </button>
            {error && <button type="button" className={styles.command} disabled={busy} onClick={() => void reload()}>
                Обновить данные
            </button>}
        </div>
        {confirmed && <p role="status" className={styles.attendanceSaved}>Изменения сохранены</p>}
    </section>;
}
