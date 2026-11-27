import { isAxiosError } from "axios";
import { TrainingDetails } from "./TrainingDetails";
import { AttendanceDeliveryStatus } from "./AttendanceDeliveryStatus";
import { useCallback, useEffect, useMemo, useState } from "react";
import { loadMyTrainings, loadRoster, loadTraining, loadTrainings, type RosterPerson, type StudentTraining, type Training, type TrainingDetail } from "./schedule2.api";
import styles from "./Schedule2Page.module.css";
import { TrainerRoster } from "./TrainerRoster";
import { TrainingWizard } from "./TrainingWizard";
import { priceLabel } from "./trainingCreation";
import { incomingAccessRequests, reviewAccessRequest, type AccessReview, type TrainerDecision } from "../../shared/api/registration.api";

type View="day"|"week"|"month";
const typeNames:Record<string,string>={GROUP:"Групповая",PERSONAL:"Персональная",OPEN:"Открытая",SPLIT:"Сплит",TRIO:"Трио"};
const clubTimeZone = "Europe/Moscow";
const clubDate = new Intl.DateTimeFormat("sv-SE", {
    year: "numeric", month: "2-digit", day: "2-digit", timeZone: clubTimeZone,
});
const clubTime = new Intl.DateTimeFormat("ru", {
    hour: "2-digit", minute: "2-digit", timeZone: clubTimeZone,
});
const padDatePart = (part: number) => String(part).padStart(2, "0");
const iso = (date: Date) => `${date.getFullYear()}-${padDatePart(date.getMonth() + 1)}-${padDatePart(date.getDate())}`;
const localDate=(value:string)=>clubDate.format(new Date(value));
const monday=(date:Date)=>{const d=new Date(date);const day=(d.getDay()+6)%7;d.setDate(d.getDate()-day);return d};
const addDays=(date:Date,n:number)=>{const d=new Date(date);d.setDate(d.getDate()+n);return d};

export function Schedule2Page({ canManageAttendance }: { canManageAttendance: boolean }) {
    const [view,setView]=useState<View>("day");
    const [selected,setSelected]=useState(() => clubDate.format(new Date()));
    const [trainings,setTrainings]=useState<StudentTraining[]|null>(null);
    const [detail,setDetail]=useState<TrainingDetail|null>(null);
    const [loading,setLoading]=useState(true);
    const [error,setError]=useState<string|null>(null);
    const [scheduleError,setScheduleError]=useState<string|null>(null);
    const [tool, setTool] = useState<"roster" | "create" | null>(null);
    const [returnToWizard, setReturnToWizard] = useState(false);
    const [roster, setRoster] = useState<RosterPerson[] | null>(null);
    const [loadingRoster, setLoadingRoster] = useState(false);
    const [requests, setRequests] = useState<AccessReview[]>([]);
    const [requestsError, setRequestsError] = useState("");
    const refreshRequests = useCallback(async () => {
        try { setRequests(await incomingAccessRequests()); setRequestsError(""); }
        catch { setRequestsError("Не удалось загрузить заявки на подтверждение"); }
    }, []);
    useEffect(() => {
        if (!canManageAttendance) return;
        void refreshRequests();
        const interval = window.setInterval(() => {
            if (document.visibilityState === "visible") void refreshRequests();
        }, 10000);
        return () => window.clearInterval(interval);
    }, [canManageAttendance, refreshRequests]);
    const range=useMemo(()=>{const current=new Date(selected+"T12:00:00");if(view==="day")return [selected,selected];if(view==="week"){const start=monday(current);return [iso(start),iso(addDays(start,6))]}return [iso(new Date(current.getFullYear(),current.getMonth(),1,12)),iso(new Date(current.getFullYear(),current.getMonth()+1,0,12))]},[selected,view]);
    const refresh=useCallback(async()=>{
        setLoading(true);
        setError(null);
        setScheduleError(null);
        try{
            const load = canManageAttendance ? loadTrainings : loadMyTrainings;
            setTrainings(await load(range[0],range[1]));
        }catch(requestError){
            setTrainings(null);
            setScheduleError(isAxiosError(requestError) && requestError.response?.status === 403
                ? "Нет доступа к расписанию"
                : "Не удалось загрузить расписание");
        }finally{setLoading(false)}
    },[canManageAttendance,range]);
    useEffect(()=>{void refresh()},[refresh]);
    async function openTool(next: "roster" | "create") {
        setLoadingRoster(true);
        setError(null);
        try {
            setRoster(await loadRoster());
            if (next === "roster") await refreshRequests();
            setTool(next);
        } catch {
            setError("Не удалось загрузить список учеников");
        } finally {
            setLoadingRoster(false);
        }
    }
    async function reviewRequest(id: string, approve: boolean): Promise<TrainerDecision> {
        const delivery = await reviewAccessRequest(id, approve);
        await refreshRequests();
        if (!delivery.temporaryPassword) {
            try { setRoster(await loadRoster()); }
            catch { setError("Решение сохранено, но не удалось обновить список учеников"); }
        }
        return delivery;
    }
    function created(value: TrainingDetail) {
        setTool(null);
        setDetail(value);
        setSelected(localDate(value.training.startTime));
        setView("day");
    }
    async function open(item:Training){setLoading(true);try{setDetail(await loadTraining(item.id))}catch{setError("Не удалось открыть тренировку")}finally{setLoading(false)}}
    if (tool && roster) return <>
        {tool === "roster" && <TrainerRoster people={roster} requests={requests} onReview={reviewRequest} onSaved={setRoster} onBack={() => {
            setTool(returnToWizard ? "create" : null);
            setReturnToWizard(false);
        }} />}
        {(tool === "create" || returnToWizard) && <div hidden={tool !== "create"}>
            <TrainingWizard people={roster} active={tool === "create"} onCreated={created} onBack={() => setTool(null)}
                onRoster={() => { setReturnToWizard(true); setTool("roster"); }} />
        </div>}
    </>;
    if(detail)return <TrainingDetails key={detail.training.id} detail={detail} onBack={()=>{setDetail(null);void refresh()}}/>;
    const visibleTrainings = loading ? null : trainings;
    return <section className={styles.page} aria-labelledby="schedule-2-title">
        <h1 id="schedule-2-title" className={styles.title}>{canManageAttendance ? "Тренерская" : "Расписание"}</h1>
        {canManageAttendance && <div className={styles.commands}>
            <button type="button" className={styles.command} disabled={loadingRoster} onClick={() => void openTool("roster")}>
                Мои ученики {requests.length > 0 && <span className={styles.requestBadge} aria-label="Заявок на подтверждение">{requests.length}</span>}
            </button>
            <button type="button" className={styles.command} disabled={loadingRoster} onClick={() => void openTool("create")}>Создать тренировку</button>
        </div>}
        {canManageAttendance && requestsError && <p role="alert" className={styles.error}>{requestsError}</p>}
        <div className={styles.tabs} role="tablist">{(["day","week","month"] as View[]).map(v=><button key={v} className={view===v?styles.activeTab:""} onClick={()=>setView(v)}>{v==="day"?"День":v==="week"?"Неделя":"Месяц"}</button>)}</div>
        <input className={styles.dateInput} type={view==="month"?"month":"date"} value={view==="month"?selected.slice(0,7):selected} onChange={e=>setSelected(view==="month"?e.target.value+"-01":e.target.value)}/>
        {(scheduleError||error)&&<p role="alert" className={styles.error}>{scheduleError||error}</p>}{loading&&<p>Загрузка…</p>}
        {visibleTrainings&&view==="day"&&<Day date={selected} trainings={visibleTrainings} onOpen={canManageAttendance ? open : undefined}/>}
        {visibleTrainings&&view==="week"&&<Week selected={selected} trainings={visibleTrainings} onSelect={date=>{setSelected(date);setView("day")}}/>}
        {visibleTrainings&&view==="month"&&<Month selected={selected} trainings={visibleTrainings} onSelect={date=>{setSelected(date);setView("day")}}/>}
    </section>;
}

function isManagedTraining(training: StudentTraining): training is Training {
    return "participantsCount" in training;
}

function Day({ date, trainings, onOpen }: {
    date: string;
    trainings: StudentTraining[];
    onOpen?: (training: Training) => void;
}) {
    const list = trainings.filter((training) => localDate(training.startTime) === date);
    return (
        <div className={styles.list}>
            {list.length === 0 && <p className={styles.empty}>На этот день тренировок нет</p>}
            {list.map((training) => {
                const heading = <>
                    <strong>{clubTime.format(new Date(training.startTime))}–{clubTime.format(new Date(training.endTime))}</strong>
                    <span>{training.title} · {typeNames[training.type] ?? training.type}</span>
                </>;
                if (onOpen && isManagedTraining(training)) {
                    return (
                        <button className={styles.training} key={training.id} onClick={() => onOpen(training)}>
                            {heading}
                            <span>{training.location || "Место не указано"} · {training.participantsCount} уч.</span>
                            {priceLabel(training.pricePerPersonKopecks) && <span>{priceLabel(training.pricePerPersonKopecks)}</span>}
                            <AttendanceDeliveryStatus status={training.sheetProjectionPending ? "NOT_SYNCED" : training.attendanceSheetSyncStatus} />
                        </button>
                    );
                }
                return (
                    <article className={styles.training} key={training.id}>
                        {heading}
                        {training.trainerName && <span>Тренер: {training.trainerName}</span>}
                        {training.location && <span>{training.location}</span>}
                    </article>
                );
            })}
        </div>
    );
}

function Week({selected,trainings,onSelect}:{selected:string;trainings:StudentTraining[];onSelect:(d:string)=>void}){const start=monday(new Date(selected+"T12:00:00"));return <div className={styles.calendarList}>{Array.from({length:7},(_,i)=>addDays(start,i)).map(d=>{const key=iso(d),count=trainings.filter(t=>localDate(t.startTime)===key).length;return <button key={key} onClick={()=>onSelect(key)}><span>{d.toLocaleDateString("ru",{weekday:"long",day:"numeric",month:"short"})}</span><b>{count>0?`● ${count}`:"—"}</b></button>})}</div>}
function Month({selected,trainings,onSelect}:{selected:string;trainings:StudentTraining[];onSelect:(d:string)=>void}){const base=new Date(selected+"T12:00:00"),first=new Date(base.getFullYear(),base.getMonth(),1,12),offset=(first.getDay()+6)%7,days=new Date(base.getFullYear(),base.getMonth()+1,0).getDate();return <div className={styles.month}><div className={styles.weekdays}>{["Пн","Вт","Ср","Чт","Пт","Сб","Вс"].map(x=><span key={x}>{x}</span>)}</div><div className={styles.grid}>{Array.from({length:offset},(_,i)=><span key={"e"+i}/>)}{Array.from({length:days},(_,i)=>{const d=new Date(base.getFullYear(),base.getMonth(),i+1,12),key=iso(d),count=trainings.filter(t=>localDate(t.startTime)===key).length;return <button className={count?styles.hasTraining:""} key={key} onClick={()=>onSelect(key)}>{i+1}{count>0&&<small>{count}</small>}</button>})}</div></div>}
