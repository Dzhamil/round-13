import { isAxiosError } from "axios";
import { TrainingDetails } from "./TrainingDetails";
import { AttendanceDeliveryStatus } from "./AttendanceDeliveryStatus";
import { useCallback, useEffect, useMemo, useState } from "react";
import { loadMyTrainings, loadTraining, loadTrainings, saveAttendance, retryAttendanceDelivery, type Participant, type StudentTraining, type Training, type TrainingDetail } from "./schedule2.api";
import styles from "./Schedule2Page.module.css";
import { IncomingVerification } from "./IncomingVerification";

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
    const [draft,setDraft]=useState<Participant[]>([]);
    const [loading,setLoading]=useState(true);
    const [saving,setSaving]=useState(false);
    const [error,setError]=useState<string|null>(null);
    const [scheduleError,setScheduleError]=useState<string|null>(null);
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
    async function open(item:Training){setLoading(true);try{const value=await loadTraining(item.id);setDetail(value);setDraft(value.participants.map(p=>({...p})))}catch{setError("Не удалось открыть тренировку")}finally{setLoading(false)}}
    function toggle(id:string){setDraft(list=>list.map(p=>p.participationId===id?{...p,attendanceStatus:p.attendanceStatus==="PRESENT"?"ABSENT":"PRESENT"}:p))}
    async function apply(){if(!detail)return;setSaving(true);setError(null);try{const value=await saveAttendance(detail.training.id,draft);setDetail(value);setDraft(value.participants.map(p=>({...p})))}catch{setError("Не удалось сохранить посещаемость. Обновите тренировку и повторите.")}finally{setSaving(false)}}
    async function retry(){
        if(!detail)return;
        setSaving(true);setError(null);
        try{
            const value=await retryAttendanceDelivery(detail.training.id);
            setDetail(value);
        }catch{setError("Не удалось повторить отправку. Сохранённая посещаемость остаётся в приложении.")}
        finally{setSaving(false)}
    }
    if(detail)return <TrainingDetails detail={detail} draft={draft} saving={saving} error={error} onBack={()=>{setDetail(null);void refresh()}} onToggle={toggle} onApply={apply} onRetry={retry}/>;
    const visibleTrainings = loading ? null : trainings;
    return <section className={styles.page} aria-labelledby="schedule-2-title">
        <h1 id="schedule-2-title" className={styles.title}>Расписание 2.0</h1>
        {canManageAttendance && trainings !== null && <IncomingVerification />}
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
                            <AttendanceDeliveryStatus status={training.attendanceSheetSyncStatus} />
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
