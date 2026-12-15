import { Component, type ErrorInfo, type ReactNode } from "react";
import { newRequestId, reportDiagnostic } from "./clientDiagnostics";

export class DiagnosticErrorBoundary extends Component<{ children: ReactNode }, { requestId: string | null }> {
    state = { requestId: null as string | null };
    static getDerivedStateFromError() { return { requestId: newRequestId() }; }
    componentDidCatch(error: Error, info: ErrorInfo) {
        reportDiagnostic({ requestId: this.state.requestId ?? undefined, errorCode: "REACT_RENDER_ERROR",
            stage: "react_render", message: error.message, stackTrace: error.stack + "\n" + info.componentStack }, error);
    }
    render() {
        return this.state.requestId ? <div role="alert" style={{ padding: 20, overflowWrap: "anywhere" }}>
            <p>Не удалось открыть приложение. Обновите страницу.</p>
            <p>Код обращения: {this.state.requestId}</p>
        </div> : this.props.children;
    }
}
