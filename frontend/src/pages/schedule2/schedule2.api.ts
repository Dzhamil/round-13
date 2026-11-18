import { http } from "../../shared/api/http";

export type AttendanceStatus = "ABSENT" | "PRESENT";
export type AttendanceSheetSyncStatus = "NEW" | "NOT_SYNCED" | "SYNCED";
export type StudentTraining = {
    id: string;
    title: string;
    type: string;
    startTime: string;
    endTime: string;
    timezone: string;
    location: string | null;
    trainerName: string | null;
};
export type Training = StudentTraining & { trainerName:string; participantsCount:number; version:number; attendanceSheetSyncStatus:AttendanceSheetSyncStatus; attendanceSheetSyncAttemptedAt:string|null; attendanceSheetSyncedAt:string|null };
export type Participant = { participationId:string; studentId:string; studentName:string; attendanceStatus:AttendanceStatus; comment:string|null; version:number };
export type TrainingDetail = { training:Training; participants:Participant[] };

export async function loadTrainings(from:string,to:string):Promise<Training[]> {
    return (await http.get<Training[]>("/schedule2/trainings",{params:{from,to}})).data;
}
export async function loadMyTrainings(from: string, to: string): Promise<StudentTraining[]> {
    return (await http.get<StudentTraining[]>("/schedule2/my-trainings", { params: { from, to } })).data;
}
export async function loadTraining(id:string):Promise<TrainingDetail> {
    return (await http.get<TrainingDetail>(`/schedule2/trainings/${id}`)).data;
}
export async function saveAttendance(id:string, participants:Participant[]):Promise<TrainingDetail> {
    return (await http.put<TrainingDetail>(`/schedule2/trainings/${id}/attendance`,{participants:participants.map(p=>({participationId:p.participationId,status:p.attendanceStatus,comment:p.comment,version:p.version}))})).data;
}

export async function retryAttendanceDelivery(id:string):Promise<TrainingDetail> {
    return (await http.post<TrainingDetail>(`/schedule2/trainings/${id}/attendance/sync-to-sheets`)).data;
}
