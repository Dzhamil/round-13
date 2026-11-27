import { type FormEvent, useEffect, useRef, useState } from "react";
import { isAxiosError } from "axios";
import { createStudent, type RosterPerson } from "./schedule2.api";
import { formatRussianPhone, normalizeRussianPhone } from "../../shared/lib/phone";
import styles from "./Schedule2Page.module.css";

export function CreateStudentDialog({ onCreated, onClose }: {
    onCreated: (person: RosterPerson) => void;
    onClose: () => void;
}) {
    const dialog = useRef<HTMLDialogElement>(null);
    const [name, setName] = useState({ surname: "", firstName: "", patronymic: "" });
    const [phone, setPhone] = useState("");
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    useEffect(() => {
        const element = dialog.current;
        element?.showModal();
        return () => element?.close();
    }, []);

    async function submit(event: FormEvent) {
        event.preventDefault();
        const number = normalizeRussianPhone(phone);
        if (!number) { setError("Введите российский номер телефона полностью"); return; }
        setBusy(true); setError("");
        try { onCreated(await createStudent({ ...name, phone: number })); }
        catch (cause) {
            setError(isAxiosError(cause) && cause.response?.data?.code === "PHONE_EXISTS"
                ? "Этот номер уже есть в приложении. Выберите ученика во вкладке «Добавить»."
                : "Не удалось создать ученика. Проверьте данные и попробуйте снова.");
        } finally { setBusy(false); }
    }

    return <dialog ref={dialog} className={styles.reviewDialog} aria-labelledby="new-student-title"
        onCancel={event => { event.preventDefault(); if (!busy) onClose(); }}>
        <h2 id="new-student-title">Новый ученик</h2>
        <form onSubmit={event => void submit(event)} className={styles.studentForm}>
            {([["surname", "Фамилия"], ["firstName", "Имя"], ["patronymic", "Отчество"]] as const)
                .map(([key, title]) => <label key={key}>{title}
                    <input className={styles.field} required maxLength={128} disabled={busy} value={name[key]}
                        onChange={event => setName(value => ({ ...value, [key]: event.target.value }))} />
                </label>)}
            <label>Телефон
                <input className={styles.field} required type="tel" autoComplete="tel" disabled={busy} value={phone}
                    onChange={event => setPhone(formatRussianPhone(event.target.value))} />
            </label>
            {error && <p role="alert" className={styles.error}>{error}</p>}
            <div className={styles.commands}>
                <button type="submit" className={styles.command} disabled={busy}>Создать</button>
                <button type="button" className={styles.back} disabled={busy} onClick={onClose}>Отмена</button>
            </div>
        </form>
    </dialog>;
}
