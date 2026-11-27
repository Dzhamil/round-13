import { useId, useState } from "react";
import { addStudents, removeStudent, type RosterPerson } from "./schedule2.api";
import type { AccessReview, TrainerDecision } from "../../shared/api/registration.api";
import { TrainerAccessReview } from "./TrainerAccessReview";
import { CreateStudentDialog } from "./CreateStudentDialog";
import styles from "./Schedule2Page.module.css";
import { usePageBack } from "../../shared/lib/PageBackAction";
import { extractPhoneDigits, normalizeRussianPhone } from "../../shared/lib/phone";

export function TrainerRoster({ people, requests, onReview, onSaved, onBack }: {
    people: RosterPerson[];
    requests: AccessReview[];
    onReview: (id: string, approve: boolean) => Promise<TrainerDecision>;
    onSaved: (roster: RosterPerson[]) => void;
    onBack: () => void;
}) {
    const id = useId();
    const [active, setActive] = useState<"mine" | "add">("mine");
    const [query, setQuery] = useState("");
    const [pending, setPending] = useState<{ id: string; linked: boolean } | null>(null);
    const [error, setError] = useState("");
    const [selectedRequest, setSelectedRequest] = useState<AccessReview | null>(null);
    const [creating, setCreating] = useState(false);
    usePageBack(onBack, pending !== null);
    const normalize = (value: string) => value.toLocaleLowerCase("ru").replaceAll("ё", "е").trim();
    const textQuery = normalize(query);
    const phoneQuery = /^[+\d()\s-]+$/.test(query)
        ? extractPhoneDigits(normalizeRussianPhone(query) ?? query) : "";
    const visible = people.filter(person => normalize(person.name).includes(textQuery)
        || (phoneQuery !== "" && extractPhoneDigits(person.name).includes(phoneQuery)));
    const linked = people.filter(person => person.linked);

    async function toggle(person: RosterPerson, checked: boolean) {
        if (pending) return;
        setPending({ id: person.id, linked: checked });
        setError("");
        try {
            onSaved(checked ? await addStudents([person.id]) : await removeStudent(person.id));
        } catch {
            setError("Не удалось сохранить выбор. Попробуйте снова.");
        } finally {
            setPending(null);
        }
    }

    return <section className={styles.page}>
        <h1>Мои ученики</h1>
        <div role="tablist" aria-label="Ученики" className={styles.rosterTabs}>
            {(["mine", "add"] as const).map(tab => <button key={tab} type="button" role="tab"
                id={id + "-" + tab} aria-controls={id + "-panel"} aria-selected={active === tab}
                onClick={() => setActive(tab)}>{tab === "mine" ? "Мои ученики" : "Добавить"}</button>)}
        </div>
        <div role="tabpanel" id={id + "-panel"} aria-labelledby={id + "-" + active}>
            {active === "mine" ? <>
                {requests.length > 0 && <ul className={styles.roster} aria-label="Заявки на подтверждение">
                    {requests.map(request => <li key={request.id}>
                        <button type="button" className={styles.accessRequest} onClick={() => setSelectedRequest(request)}>
                            <span>{[request.surname, request.firstName, request.patronymic].filter(Boolean).join(" ") || request.phone}
                                {request.purpose === "RESET_PASSWORD" && <small className={styles.requestPurpose}>
                                    {request.status === "APPROVED" ? "Временный пароль выдан" : "Восстановление пароля"}
                                </small>}
                            </span>
                            <span className={styles.requestDot} aria-label="Ожидает подтверждения" />
                        </button>
                    </li>)}
                </ul>}
                {linked.length ? <ul className={styles.roster} aria-label="Подтверждённые ученики">
                    {linked.map(person => <li key={person.id}>{person.name}</li>)}
                </ul> : requests.length === 0 && <p>Учеников пока нет</p>}
            </> : <>
                <button type="button" className={styles.command} disabled={pending !== null}
                    onClick={() => setCreating(true)}>Создать ученика</button>
                <input type="search" className={styles.field} aria-label="Поиск по имени, телефону или нику" placeholder="Имя, телефон или ник"
                    value={query} onChange={event => setQuery(event.target.value)} />
                <div className={styles.choiceList}>
                    {visible.length === 0 && <p>Никого не найдено</p>}
                    {visible.map(person => <label key={person.id} className={styles.checkRow}>
                        <span>{person.name}</span>
                        <input type="checkbox" checked={pending?.id === person.id ? pending.linked : person.linked}
                            disabled={pending !== null} onChange={event => void toggle(person, event.target.checked)} />
                    </label>)}
                </div>
            </>}
        </div>
        {error && <p role="alert" className={styles.error}>{error}</p>}
        {selectedRequest && <TrainerAccessReview request={selectedRequest} onReview={onReview}
            onClose={() => setSelectedRequest(null)} />}
        {creating && <CreateStudentDialog onClose={() => setCreating(false)} onCreated={person => {
            onSaved([...people.filter(existing => existing.id !== person.id), person]
                .sort((left, right) => left.name.localeCompare(right.name, "ru")));
            setCreating(false); setActive("mine"); setQuery("");
        }} />}
    </section>;
}
