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
export type Training = StudentTraining & { trainerName:string; participantsCount:number; version:number; attendanceSheetSyncStatus:AttendanceSheetSyncStatus; attendanceSheetSyncAttemptedAt:string|null; attendanceSheetSyncedAt:string|null; pricePerPersonKopecks:number|null; sheetProjectionPending:boolean };
export type Participant = { participationId:string; studentId:string; studentName:string; attendanceStatus:AttendanceStatus; comment:string|null; version:number; paid:boolean };
export type TrainingDetail = { training:Training; participants:Participant[] };
export type AttendanceUpdate = { participants: {
    participationId: string; status: AttendanceStatus; paid: boolean; comment: string | null; version: number;
}[] };
export type RosterPerson = { id: string; name: string; linked: boolean };
export type NewStudent = { phone: string; surname: string; firstName: string; patronymic: string };
export type CreateTraining = {
    requestId: string; title: string; type: "GROUP" | "PERSONAL"; start: string; repeatWeekly: boolean;
    durationMinutes: number; pricePerPersonKopecks: number; studentIds: string[];
};

const rosterPath = "/trainer/students/schedule-roster";
export async function createStudent(student: NewStudent): Promise<RosterPerson> {
    return (await http.post<RosterPerson>(`${rosterPath}/new`, student)).data;
}
export async function loadRoster(): Promise<RosterPerson[]> {
    return (await http.get<RosterPerson[]>(rosterPath)).data;
}
export async function addStudents(studentIds: string[]): Promise<RosterPerson[]> {
    return (await http.post<RosterPerson[]>(rosterPath, { studentIds })).data;
}
export async function removeStudent(studentId: string): Promise<RosterPerson[]> {
    return (await http.delete<RosterPerson[]>(`${rosterPath}/${studentId}`)).data;
}
export async function createTraining(request: CreateTraining): Promise<TrainingDetail> {
    return (await http.post<TrainingDetail>("/schedule2/trainings", request, { timeout: 60000 })).data;
}

export async function loadTrainings(from:string,to:string):Promise<Training[]> {
    return (await http.get<Training[]>("/schedule2/trainings",{params:{from,to}})).data;
}
export async function loadMyTrainings(from: string, to: string): Promise<StudentTraining[]> {
    return (await http.get<StudentTraining[]>("/schedule2/my-trainings", { params: { from, to } })).data;
}
export async function loadTraining(id:string):Promise<TrainingDetail> {
    return (await http.get<TrainingDetail>(`/schedule2/trainings/${id}`)).data;
}
export async function saveAttendance(id: string, request: AttendanceUpdate): Promise<TrainingDetail> {
    return (await http.put<TrainingDetail>(`/schedule2/trainings/${id}/attendance`, request, { timeout: 60000 })).data;
}
