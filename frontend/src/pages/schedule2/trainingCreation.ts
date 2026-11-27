const clubZone = "Europe/Moscow";
export const todayInClub = () => new Intl.DateTimeFormat("sv-SE", { timeZone: clubZone }).format(new Date());
export const weekdays = ["Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"];
export const weekdayOf = (date: string) => (new Date(date + "T00:00:00Z").getUTCDay() + 6) % 7;

export function addDaysToDate(date: string, days: number) {
    const value = new Date(date + "T00:00:00Z");
    value.setUTCDate(value.getUTCDate() + days);
    return value.toISOString().slice(0, 10);
}

export function firstDate(weekday: number, time: string) {
    const today = todayInClub();
    const offset = (weekday - weekdayOf(today) + 7) % 7;
    const date = addDaysToDate(today, offset);
    return new Date(date + "T" + time + ":00+03:00").getTime() <= Date.now()
        ? addDaysToDate(date, 7) : date;
}

export function toKopecks(value: string): number | null {
    const match = /^(\d+)(?:[,.](\d{1,2}))?$/.exec(value.trim());
    if (!match) return null;
    const cents = Number(match[1]) * 100 + Number((match[2] ?? "").padEnd(2, "0"));
    return cents <= 99999999999 ? cents : null;
}

export function priceLabel(kopecks: number | null | undefined) {
    if (kopecks == null) return null;
    return new Intl.NumberFormat("ru", { style: "currency", currency: "RUB", minimumFractionDigits: kopecks % 100 ? 2 : 0 })
        .format(kopecks / 100) + " за человека";
}
