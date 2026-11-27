import type { AttendanceSheetSyncStatus } from "./schedule2.api";
import styles from "./Schedule2Page.module.css";

const labels: Record<AttendanceSheetSyncStatus, string> = {
    NEW: "Ожидает отметки",
    SYNCED: "Передано в таблицу",
    NOT_SYNCED: "",
};

export function AttendanceDeliveryStatus({ status = "NEW" }: { status: AttendanceSheetSyncStatus }) {
    if (status === "NOT_SYNCED") return null;
    const color = status === "SYNCED" ? styles.deliverySynced
        : styles.deliveryNew;
    return <span role="status" className={`${styles.deliveryStatus} ${color}`}>{labels[status]}</span>;
}
