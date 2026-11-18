import { useEffect, useState } from "react";
import { http } from "../../shared/api/http";
type Item={id:string;studentName:string;trainingTypes:string[]};
export function IncomingVerification() {
    const [items, setItems] = useState<Item[]>([]);
    const [open, setOpen] = useState(false);

    async function load() {
        setItems((await http.get<Item[]>("/verification/incoming")).data);
    }

    useEffect(() => {
        void load().catch(() => setItems([]));
    }, []);

    async function review(id: string, approve: boolean) {
        await http.post(`/verification/${id}/review`, { dataConfirmed: approve, relationshipConfirmed: approve });
        await load();
    }

    if (items.length === 0) return null;

    return (
        <section>
            <button type="button" aria-expanded={open} onClick={() => setOpen((value) => !value)}>
                Заявки ({items.length})
            </button>
            {open && items.map((item) => (
                <div key={item.id} style={{ background: "#222", padding: 10, marginTop: 6, borderRadius: 10 }}>
                    <b>{item.studentName}</b>
                    <p>{item.trainingTypes.join(", ")}</p>
                    <button type="button" onClick={() => void review(item.id, true)}>Подтвердить данные и связь</button>
                    <button type="button" onClick={() => void review(item.id, false)}>Отклонить</button>
                </div>
            ))}
        </section>
    );
}
