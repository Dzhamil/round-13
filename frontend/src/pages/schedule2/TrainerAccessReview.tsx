import { useEffect, useRef, useState } from "react";
import type { AccessReview, TrainerDecision } from "../../shared/api/registration.api";
import styles from "./Schedule2Page.module.css";

export function TrainerAccessReview({ request, onReview, onClose }: {
    request: AccessReview;
    onReview: (id: string, approve: boolean) => Promise<TrainerDecision>;
    onClose: () => void;
}) {
    const dialog = useRef<HTMLDialogElement>(null);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState("");
    const [delivery, setDelivery] = useState<TrainerDecision | null>(null);
    const [copied, setCopied] = useState(false);
    const recovery = request.purpose === "RESET_PASSWORD";
    useEffect(() => {
        const element = dialog.current;
        element?.showModal();
        return () => element?.close();
    }, []);

    async function review(approve: boolean) {
        setBusy(true); setError("");
        try {
            const result = await onReview(request.id, approve);
            if (result.temporaryPassword) setDelivery(result);
            else onClose();
        }
        catch { setError("Не удалось сохранить решение. Попробуйте снова."); }
        finally { setBusy(false); }
    }

    return <dialog ref={dialog} className={styles.reviewDialog} aria-labelledby="review-title"
        onCancel={event => { event.preventDefault(); if (!busy) onClose(); }}>
        <h2 id="review-title">{recovery ? "Восстановление пароля"
            : request.purpose === "PROFILE_CONFIRMATION" ? "Подтвердить ученика?" : "Подтвердить человека?"}</h2>
        <p>{[request.surname, request.firstName, request.patronymic].filter(Boolean).join(" ")}</p>
        <p><a href={"tel:" + request.phone}>{request.phone}</a></p>
        {error && <p role="alert" className={styles.error}>{error}</p>}
        {delivery?.temporaryPassword ? <>
            <p>Временный пароль</p>
            <output aria-label="Временный пароль" className={styles.recoverySecret}>{delivery.temporaryPassword}</output>
            {delivery.expiresAt && <p>Действует до {new Date(delivery.expiresAt).toLocaleString("ru-RU")}</p>}
            <button type="button" className={styles.command} onClick={async () => {
                try { await navigator.clipboard.writeText(delivery.temporaryPassword!); setCopied(true); }
                catch { setError("Не удалось скопировать временный пароль"); }
            }}>{copied ? "Скопировано" : "Скопировать пароль"}</button>
        </> : <div className={styles.commands}>
            <button type="button" className={styles.command} disabled={busy} onClick={() => void review(true)}>
                {recovery ? request.status === "APPROVED" ? "Выдать новый временный пароль" : "Выдать временный пароль" : "Да, подтвердить"}
            </button>
            {request.status !== "APPROVED" && <button type="button" className={styles.command} disabled={busy}
                onClick={() => void review(false)}>Нет, отклонить</button>}
        </div>}
        <button type="button" className={styles.back} disabled={busy} onClick={onClose}>Закрыть</button>
    </dialog>;
}
