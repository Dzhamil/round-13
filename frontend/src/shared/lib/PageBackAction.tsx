import { createContext, useContext, useEffect, useMemo, useRef, useState, type Dispatch, type PropsWithChildren, type SetStateAction } from "react";

type BackAction = { run: () => void; disabled: boolean };
export const PageBackContext = createContext<{
    action: BackAction | null;
    setAction: Dispatch<SetStateAction<BackAction | null>>;
} | null>(null);

export function PageBackProvider({ children }: PropsWithChildren) {
    const [action, setAction] = useState<BackAction | null>(null);
    const value = useMemo(() => ({ action, setAction }), [action]);
    return <PageBackContext.Provider value={value}>{children}</PageBackContext.Provider>;
}

export function usePageBack(run: () => void, disabled = false, active = true) {
    const setAction = useContext(PageBackContext)?.setAction;
    const latest = useRef(run);
    latest.current = run;
    useEffect(() => {
        if (!setAction || !active) return;
        const action = { run: () => latest.current(), disabled };
        setAction(action);
        return () => setAction(current => current === action ? null : current);
    }, [setAction, disabled, active]);
}
