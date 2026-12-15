import { installBrowserDiagnostics, reportDiagnostic } from "./shared/diagnostics/clientDiagnostics";

installBrowserDiagnostics();
void import("./main").catch(error => {
    const id = reportDiagnostic({ errorCode: "BOOTSTRAP_ERROR", stage: "application_bootstrap",
        message: error?.message, stackTrace: error?.stack }, error);
    const root = document.getElementById("root");
    if (root) root.textContent = `Не удалось загрузить приложение. Обновите страницу. Код обращения: ${id}`;
});
