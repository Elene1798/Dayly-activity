(() => {
    if (window.__siteUnloadGuardInstalled) return;
    window.__siteUnloadGuardInstalled = true;

    let hasUserInteracted = false;

    const markInteracted = () => {
        hasUserInteracted = true;
    };

    window.addEventListener('pointerdown', markInteracted, { passive: true });
    window.addEventListener('keydown', markInteracted, { passive: true });

    // Позволяет при необходимости временно отключить guard (например, при осознанном выходе)
    window.__siteUnloadGuard = {
        enabled: true,
        disableForNextNavigation() {
            this.enabled = false;
            setTimeout(() => {
                this.enabled = true;
            }, 1500);
        }
    };

    window.addEventListener('beforeunload', (event) => {
        if (!window.__siteUnloadGuard.enabled) return;
        if (!hasUserInteracted && !document.hasFocus()) return;

        event.preventDefault();
        event.returnValue = '';
    });
})();