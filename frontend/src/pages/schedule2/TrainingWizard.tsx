import { isAxiosError } from "axios";
import { useState, type FormEvent } from "react";
import { createTraining, type CreateTraining, type RosterPerson, type TrainingDetail } from "./schedule2.api";
import { firstDate, todayInClub, toKopecks, weekdayOf, weekdays } from "./trainingCreation";
import styles from "./Schedule2Page.module.css";
import { usePageBack } from "../../shared/lib/PageBackAction";

type Step = "type" | "weekday" | "time" | "repeat" | "date" | "details" | "students";
const titleFor = { GROUP: "Групповая тренировка", PERSONAL: "Персональная тренировка" };
const headings: Record<Step, string> = {
    type: "Групповая тренировка?", weekday: "В какой день недели?", time: "Во сколько начало?",
    repeat: "Повторять каждую неделю?", date: "На какую дату?",
    details: "Параметры тренировки", students: "Участники тренировки",
};

export function TrainingWizard({ people, onCreated, onBack, onRoster, active = true }: {
    people: RosterPerson[];
    onCreated: (detail: TrainingDetail) => void;
    onBack: () => void;
    onRoster: () => void;
    active?: boolean;
}) {
    const [step, setStep] = useState<Step>("type");
    const [type, setType] = useState<CreateTraining["type"]>("GROUP");
    const [weekday, setWeekday] = useState(0);
    const [time, setTime] = useState("18:00");
    const [repeat, setRepeat] = useState(false);
    const [date, setDate] = useState("");
    const [title, setTitle] = useState("");
    const [duration, setDuration] = useState("60");
    const [price, setPrice] = useState("");
    const [selected, setSelected] = useState<string[]>([]);
    const [adding, setAdding] = useState(false);
    const [request, setRequest] = useState<CreateTraining | null>(null);
    const [saving, setSaving] = useState(false);
    const [error, setError] = useState("");
    const linked = people.filter(person => person.linked);
    const steps: Step[] = ["type", "weekday", "time", "repeat", ...(repeat ? [] : ["date" as const]), "details", "students"];
    usePageBack(() => step === "type" ? onBack() : go(steps[steps.indexOf(step) - 1]), saving || request !== null, active);

    function go(next: Step) {
        setError("");
        setStep(next);
    }

    function chooseType(value: CreateTraining["type"]) {
        setType(value);
        setTitle(titleFor[value]);
        setSelected(value === "PERSONAL" ? selected.slice(0, 1) : selected);
        go("weekday");
    }

    function chooseRepeat(value: boolean) {
        const start = firstDate(weekday, time);
        setRepeat(value);
        setDate(start);
        go(value ? "details" : "date");
    }

    async function submit(event: FormEvent) {
        event.preventDefault();
        if (step === "date" && (weekdayOf(date) !== weekday || new Date(date + "T" + time + ":00+03:00").getTime() <= Date.now())) {
            setError("Выберите будущую дату, совпадающую с днём недели.");
            return;
        }
        const kopecks = toKopecks(price);
        if (step === "details" && (kopecks == null || !title.trim())) {
            setError("Укажите название и стоимость за человека в рублях.");
            return;
        }
        if (step !== "students") {
            go(steps[steps.indexOf(step) + 1]);
            return;
        }
        if (selected.length === 0 || kopecks == null || saving) return;
        setError("");
        setSaving(true);
        const payload = request ?? { requestId: crypto.randomUUID(), type, title: title.trim(), start: date + "T" + time,
            repeatWeekly: repeat, durationMinutes: Number(duration), pricePerPersonKopecks: kopecks, studentIds: selected };
        setRequest(payload);
        try {
            onCreated(await createTraining(payload));
        } catch (failure) {
            const rejected = isAxiosError(failure) && [400, 403, 409].includes(failure.response?.status ?? 0);
            if (rejected) setRequest(null);
            const message = isAxiosError(failure) ? failure.response?.data?.message : null;
            setError(rejected && typeof message === "string" ? message
                : "Не удалось получить подтверждение. Нажмите «Повторить», чтобы проверить сохранение.");
        } finally {
            setSaving(false);
        }
    }

    return <section className={styles.page}>
        <h1>{headings[step]}</h1>
        <form className={styles.wizard} onSubmit={event => void submit(event)}>
            {step === "type" && <div className={styles.choiceGrid}>
                <button type="button" onClick={() => chooseType("GROUP")}>Да, групповая</button>
                <button type="button" onClick={() => chooseType("PERSONAL")}>Нет, персональная</button>
            </div>}
            {step === "weekday" && <div className={styles.choiceGrid}>
                {weekdays.map((day, index) => <button type="button" key={day} onClick={() => { setWeekday(index); go("time"); }}>{day}</button>)}
            </div>}
            {step === "time" && <label>Время (МСК)<input type="time" className={styles.field} required value={time}
                onChange={event => setTime(event.target.value)} /></label>}
            {step === "repeat" && <div className={styles.choiceGrid}>
                <button type="button" onClick={() => chooseRepeat(true)}>Да, каждую неделю</button>
                <button type="button" onClick={() => chooseRepeat(false)}>Нет, один раз</button>
            </div>}
            {step === "date" && <label>Дата тренировки<input type="date" className={styles.field} required min={todayInClub()}
                value={date} onChange={event => setDate(event.target.value)} /></label>}
            {step === "details" && <>
                <label>Название<input className={styles.field} required maxLength={256} value={title} onChange={event => setTitle(event.target.value)} /></label>
                <label>Длительность, мин<input className={styles.field} type="number" required min={1} max={1440}
                    value={duration} onChange={event => setDuration(event.target.value)} /></label>
                <label>Стоимость за человека, ₽<input className={styles.field} required inputMode="decimal" value={price}
                    onChange={event => setPrice(event.target.value)} /></label>
            </>}
            {step === "students" && <>
                {linked.length === 0 && <>
                    <p>В вашем списке пока нет учеников.</p>
                    <button type="button" className={styles.command} onClick={onRoster}>Добавить учеников</button>
                </>}
                {type === "GROUP" && <ul className={styles.roster}>{linked.filter(person => selected.includes(person.id)).map(person =>
                    <li key={person.id}>{person.name}<button type="button" disabled={saving || request !== null} aria-label={`Убрать: ${person.name}`}
                        onClick={() => setSelected(selected.filter(id => id !== person.id))}>×</button></li>)}</ul>}
                {type === "GROUP" && selected.length < linked.length && <button type="button" className={styles.command} disabled={saving || request !== null}
                    onClick={() => setAdding(!adding)} aria-expanded={adding}>+ Добавить ученика</button>}
                {(type === "PERSONAL" || adding) && <div className={styles.choiceList}>
                    {linked.filter(person => type === "PERSONAL" || !selected.includes(person.id)).map(person =>
                        <button type="button" key={person.id} aria-pressed={selected.includes(person.id)} disabled={saving || request !== null}
                            onClick={() => {
                                setSelected(type === "PERSONAL" ? [person.id] : [...selected, person.id]);
                                setAdding(false);
                            }}>{person.name}</button>)}
                </div>}
            </>}
            {error && <p role="alert" className={styles.error}>{error}</p>}
            {["time", "date", "details", "students"].includes(step) && <button className={styles.command} type="submit"
                disabled={saving || (step === "students" && selected.length === 0)}>
                {step !== "students" ? "Далее" : saving ? "Сохранение…" : request ? "Повторить" : "Готово"}
            </button>}
        </form>
    </section>;
}
