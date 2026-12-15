import React from "react";
import ReactDOM from "react-dom/client";
import { RouterProvider } from "react-router-dom";
import { StartupSplash } from "./app/StartupSplash";
import { router } from "./app/router";
import "./index.css";
import { DiagnosticErrorBoundary } from "./shared/diagnostics/DiagnosticErrorBoundary";

ReactDOM.createRoot(document.getElementById("root") as HTMLElement).render(
    <React.StrictMode>
        <DiagnosticErrorBoundary>
        <StartupSplash>
            <RouterProvider router={router} />
        </StartupSplash>
        </DiagnosticErrorBoundary>
    </React.StrictMode>
);
