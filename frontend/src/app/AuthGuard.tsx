import { type ReactNode, useEffect, useState } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { getMe, type MeResponse } from "../shared/api/account.api";
import { clearAuthTokens, getAccessToken } from "../shared/lib/tokens";
import { isProfileComplete } from "../pages/profile/lib/profile.completeness";
import Loader from "../shared/ui/Loader/Loader";

export function AuthGuard({ children }: { children: ReactNode | ((me: MeResponse) => ReactNode) }) {
    const token = getAccessToken();
    const location = useLocation();
    const [checked, setChecked] = useState<{
        token: string; path: string; me: MeResponse | null;
    } | null>(null);

    useEffect(() => {
        if (!token) return;
        let cancelled = false;
        getMe().then(me => {
            if (!cancelled) setChecked({ token, path: location.pathname, me });
        }).catch(() => {
            if (!cancelled) {
                clearAuthTokens();
                setChecked({ token, path: location.pathname, me: null });
            }
        });
        return () => { cancelled = true; };
    }, [token, location.pathname]);

    if (!token || (checked?.token === token && checked.me === null)) {
        return <Navigate to="/auth" replace state={{ from: location.pathname }} />;
    }
    // Never mount a protected page while its access check is pending.
    if (!checked?.me || checked.token !== token || checked.path !== location.pathname) {
        return <Loader text="Проверяем профиль..." />;
    }
    if (!isProfileComplete(checked.me) && location.pathname !== "/profile") {
        return <Navigate to="/profile?verify=1" replace />;
    }
    return <>{typeof children === "function" ? children(checked.me) : children}</>;
}
