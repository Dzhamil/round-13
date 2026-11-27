import { type FormEvent, useState } from "react";
import { useNavigate } from "react-router-dom";
import { isAxiosError } from "axios";
import { appStyles } from "../../../app/app.styles";
import ErrorText from "../../../shared/ui/ErrorText";
import { Button } from "../../../shared/ui/Button";
import { login, phoneEntry, setFirstPassword } from "../../../shared/api/auth.api";
import { register, storedRegistration, storeRegistration, type RegistrationStarted } from "../../../shared/api/registration.api";
import { formatRussianPhone, normalizeRussianPhone } from "../../../shared/lib/phone";
import { clearAuthTokens, setAuthTokens } from "../../../shared/lib/tokens";
import { RegistrationVerification } from "./RegistrationVerification";
import { PasswordRecoveryPage } from "./PasswordRecoveryPage";

type Mode = "phone" | "login" | "first" | "register";
const inputStyle = { width: "100%", boxSizing: "border-box" as const, padding: 12, borderRadius: 8, fontSize: 16 };
const labelStyle = { display: "grid", gap: 6 };
const secondaryStyle = { background: "none", border: 0, padding: 10, color: "inherit", cursor: "pointer" };

export function WebAuthPage() {
    const navigate = useNavigate();
    const [registration, setRegistration] = useState(storedRegistration);
    const [phone, setPhone] = useState(registration?.phone ?? "");
    const [password, setPassword] = useState("");
    const [confirmation, setConfirmation] = useState("");
    const [mode, setMode] = useState<Mode>("phone");
    const [name, setName] = useState({ surname: "", firstName: "", patronymic: "" });
    const [isLoading, setIsLoading] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [info, setInfo] = useState("");
    const [recovering, setRecovering] = useState(false);

    function pending(started: RegistrationStarted, number: string): void {
        const session = { ...started, phone: number };
        clearAuthTokens();
        storeRegistration(session);
        setRegistration(session);
    }

    function back(): void {
        storeRegistration(null);
        setRegistration(null);
        setMode("phone");
        setError(null);
    }

    async function signIn(number: string): Promise<void> {
        const result = await login({ phone: number, password });
        if ("registration" in result) pending(result.registration, number);
        else {
            storeRegistration(null);
            setRegistration(null);
            setAuthTokens(result);
            navigate("/", { replace: true });
        }
    }

    async function submit(event: FormEvent): Promise<void> {
        event.preventDefault();
        const number = normalizeRussianPhone(phone);
        if (!number) { setError("Введите российский номер телефона полностью"); return; }
        if ((mode === "first" || mode === "register") && password.length < 8) { setError("Пароль должен содержать не меньше 8 символов"); return; }
        if ((mode === "first" || mode === "register") && new TextEncoder().encode(password).length > 72) { setError("Пароль слишком длинный"); return; }
        if ((mode === "first" || mode === "register") && password !== confirmation) { setError("Пароли не совпадают"); return; }
        setIsLoading(true); setError(null); setInfo("");
        try {
            if (mode === "phone") {
                const { step } = await phoneEntry(number);
                changeMode(step === "FIRST_PASSWORD" ? "first" : step === "REGISTER" ? "register" : "login");
                return;
            }
            if (mode === "register") {
                pending(await register({ ...name, phone: number, password, passwordConfirmation: confirmation }), number);
                return;
            }
            if (mode === "first") {
                await setFirstPassword({ phone: number, password, passwordConfirmation: confirmation });
                setMode("login"); setConfirmation("");
            }
            await signIn(number);
        } catch (cause) {
            setError(isAxiosError(cause) ? cause.response?.data?.message ?? "Не удалось войти. Проверьте данные."
                : "Не удалось войти. Попробуйте ещё раз.");
        } finally { setIsLoading(false); }
    }

    function changeMode(next: Mode): void {
        setMode(next); setPassword(""); setConfirmation(""); setError(null); setInfo("");
    }

    if (recovering) return <div style={appStyles.section}>
        <PasswordRecoveryPage initialPhone={phone} onBack={() => setRecovering(false)} onComplete={number => {
            setPhone(number); setPassword(""); setConfirmation(""); setError(null); setMode("login");
            setRecovering(false); setInfo("Пароль изменён. Войдите с новым паролем.");
        }} />
    </div>;

    if (registration) return <div style={appStyles.section}>
        <RegistrationVerification session={registration} onBack={back} onApproved={async () => {
            if (!password) { back(); setInfo("Аккаунт подтверждён. Войдите со своим паролем."); return; }
            await signIn(registration.phone);
        }} />
    </div>;

    return <div style={appStyles.section}>
        <h2 style={{ margin: "0 0 12px 0", fontSize: 18 }}>
            {mode === "first" ? "Установка первого пароля" : mode === "register" ? "Регистрация в Round13" : "Вход в Round13"}
        </h2>
        <form onSubmit={event => void submit(event)} style={{ display: "grid", gap: 12 }}>
            {mode === "register" && ([
                ["surname", "Фамилия"], ["firstName", "Имя"], ["patronymic", "Отчество"],
            ] as const).map(([field, title]) => <label key={field} style={labelStyle}>
                <span>{title}</span>
                <input required maxLength={128} value={name[field]} disabled={isLoading}
                    autoComplete={field === "surname" ? "family-name" : field === "firstName" ? "given-name" : "additional-name"}
                    onChange={event => setName(current => ({ ...current, [field]: event.target.value }))} style={inputStyle} />
            </label>)}
            <label style={labelStyle}>
                <span>Телефон</span>
                <input type="tel" autoComplete="tel" disabled={isLoading || mode === "first"} value={phone} placeholder="+7 (939) 393-09-20"
                    onChange={event => setPhone(formatRussianPhone(event.target.value))} style={inputStyle} />
            </label>
            {mode !== "phone" && <label style={labelStyle}>
                <span>Пароль</span>
                <input type="password" autoComplete={mode === "login" ? "current-password" : "new-password"}
                    disabled={isLoading} value={password} onChange={event => setPassword(event.target.value)} style={inputStyle} />
            </label>}
            {(mode === "first" || mode === "register") && <label style={labelStyle}>
                <span>Подтвердите пароль</span>
                <input type="password" autoComplete="new-password" value={confirmation} disabled={isLoading}
                    onChange={event => setConfirmation(event.target.value)} style={inputStyle} />
            </label>}
            <Button type="submit" disabled={isLoading || (mode === "phone" ? !phone : !password || mode !== "login" && !confirmation)}>
                {isLoading ? "Подождите..." : mode === "phone" ? "Продолжить" : mode === "first" ? "Сохранить и войти" : mode === "register" ? "Зарегистрироваться" : "Войти"}
            </Button>
        </form>
        <div style={{ display: "grid", gap: 4, marginTop: 8 }}>
            {(mode === "login" || mode === "phone") ? <>
                <button type="button" disabled={isLoading} onClick={() => { setError(null); setRecovering(true); }}
                    style={secondaryStyle}>Забыл пароль</button>
                <button type="button" disabled={isLoading} onClick={() => changeMode("register")} style={secondaryStyle}>Зарегистрироваться</button>
            </> : <button type="button" disabled={isLoading} onClick={() => changeMode("phone")} style={secondaryStyle}>Вернуться ко входу</button>}
        </div>
        {info && <p role="status">{info}</p>}
        {error && <ErrorText message={error} />}
    </div>;
}

