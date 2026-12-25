document.addEventListener('DOMContentLoaded', () => {
    const container = document.getElementById('swipe-container');
    const cards = Array.from(document.querySelectorAll('.swipe-card'));

    const emptyState = document.getElementById('empty-state');
    const navBackBtn = document.getElementById('nav-back-btn');

    let currentIndex = 0;
    let startX = 0;
    let currentX = 0;
    let isDragging = false;
    let isClick = false;
    let activeCard = null;

    // Состояния занятия
    let isActivityActive = false;
    let timerInterval = null;
    let remainingTime = 0;
    let endTime = 0;
    let isPaused = false;
    let lastSpentSeconds = 0;

    const states = {
        WAITING: 'waiting',
        ACTIVE: 'active',
        RESULT: 'result'
    };

    const CIRCLE_LENGTH = 283;
    const CHALLENGE_STORAGE_KEY = 'daily_activity_challenges_v1';

    // --------------------------------------------------
    // 1. ВСПОМОГАТЕЛЬНЫЕ ФУНКЦИИ
    // --------------------------------------------------

    function getActivityId(card) {
        if (!card) return null;
        if (card.dataset.activityId) return card.dataset.activityId;
        if (card.dataset.id) return card.dataset.id;

        const form = card.querySelector('.completion-button')?.closest('form');
        const action = form?.action || '';
        const match = action.match(/\/activity\/(\d+)\/toggle-complete/);
        if (match) return match[1];

        const input = card.querySelector(
            'input[name="activityId"], input[name="id"]'
        );
        return input?.value || null;
    }

    function isAuthenticated() {
        return document.body.dataset.authenticated === 'true';
    }

    function getCsrf() {
        return document.querySelector('input[name="_csrf"]')?.value
            || document.querySelector('meta[name="_csrf"]')?.content
            || '';
    }

    function csrfParam() {
        const input = document.querySelector('input[name="_csrf"]');
        return input ? input.name : '_csrf';
    }

    function getDuration(card) {
        const dataDuration = parseInt(card.dataset.duration, 10);
        if (dataDuration > 0) return dataDuration;

        const text = card.innerText || '';
        const match = text.match(/(?:⏱\s*)?(\d+)\s*(?:минут(?:а|ы)?|мин\.?)/i);
        return match ? parseInt(match[1], 10) : 30;
    }

    function splitInstructionLines(rawText) {
        if (!rawText) return [];

        const normalized = String(rawText)
            .replace(/\r\n/g, '\n')
            .replace(/\r/g, '\n');

        return normalized
            .split(/\n+/)
            .map(line =>
                line
                    .replace(/^[\s•\-–—*]+/, '')
                    .replace(/^\d+[.)]\s*/, '')
                    .trim()
            )
            .filter(Boolean);
    }

    function getInstructions(card) {
        let source = card.querySelector(
            '.activity-instructions, .instructions, [data-instructions]'
        );

        if (!source) {
            const headings = Array.from(
                card.querySelectorAll('h2, h3, h4, strong, b')
            );
            const heading = headings.find(el =>
                /инструкция|что нужно сделать/i.test(el.textContent)
            );

            if (heading) {
                source = heading.parentElement;
                if (source && source.children.length <= 1) {
                    source = source.nextElementSibling || source;
                }
            }
        }

        if (!source) return [];

        const elements = source.querySelectorAll('li');
        if (elements.length) {
            return Array.from(elements).flatMap(el => splitInstructionLines(el.textContent));
        }

        const paragraphs = Array.from(source.querySelectorAll('p'));
        if (paragraphs.length) {
            return Array.from(paragraphs).flatMap(el => splitInstructionLines(el.textContent));
        }

        const text = source.innerText || source.textContent || '';
        return splitInstructionLines(text);
    }

    function getInterestingFact(card) {
        let source = card.querySelector(
            '.fact-section .activity-text, .fact-section p, [data-interesting-fact]'
        );
        if (source) {
            const text = source.textContent.trim();
            if (text) return text;
        }

        const headings = Array.from(card.querySelectorAll('h2, h3, h4, strong, b'));
        const heading = headings.find(el => /интересный факт/i.test(el.textContent));

        if (heading) {
            let next = heading.nextElementSibling;
            if (!next && heading.parentElement) {
                next = heading.parentElement.nextElementSibling;
            }
            if (next) {
                const text = next.textContent.trim();
                if (text) return text;
            }
        }

        return null;
    }

    function formatTime(seconds) {
        const minutes = Math.floor(seconds / 60);
        const secs = seconds % 60;
        return `${String(minutes).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
    }

    function escapeHtml(value) {
        return String(value ?? '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function copyText(text) {
        if (navigator.clipboard && window.isSecureContext) {
            return navigator.clipboard.writeText(text).then(() => true).catch(() => false);
        }
        const textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        textarea.style.opacity = '0';
        document.body.appendChild(textarea);
        textarea.select();
        const copied = document.execCommand('copy');
        textarea.remove();
        return Promise.resolve(copied);
    }

    function getCurrentUsername() {
        const el = document.querySelector('.site-header-username span');
        return el?.textContent?.trim() || 'Вы';
    }

    function getIncomingChallenge() {
        const params = new URLSearchParams(window.location.search);
        const name = params.get('challenger');
        const time = params.get('challengerTime');
        const activityId = params.get('challengeActivity');

        if (!name && !activityId) return null;
        return {
            name: (name || 'Друг').trim(),
            time: time ? (parseInt(time, 10) || 0) : 0,
            activityId: activityId || null
        };
    }

    function loadChallengeStore() {
        try {
            const raw = localStorage.getItem(CHALLENGE_STORAGE_KEY);
            const parsed = raw ? JSON.parse(raw) : {};
            return parsed && typeof parsed === 'object' ? parsed : {};
        } catch (err) {
            return {};
        }
    }

    function saveChallengeStore(store) {
        try {
            localStorage.setItem(CHALLENGE_STORAGE_KEY, JSON.stringify(store));
        } catch (err) {
            // Игнорируем ошибки квоты/приватного режима
        }
    }

    function upsertChallengeParticipant(activityId, participant) {
        if (!activityId || !participant?.name) return;

        const key = String(activityId);
        const store = loadChallengeStore();
        const list = Array.isArray(store[key]) ? store[key] : [];
        const normalizedName = participant.name.trim().toLowerCase();

        const existingIndex = list.findIndex(
            item => item.name.trim().toLowerCase() === normalizedName
        );

        if (existingIndex !== -1) {
            const prev = list[existingIndex];
            list[existingIndex] = {
                name: prev.name,
                timeSeconds:
                    participant.timeSeconds != null
                        ? participant.timeSeconds
                        : prev.timeSeconds ?? null,
                updatedAt: Date.now()
            };
        } else {
            list.push({
                name: participant.name.trim(),
                timeSeconds: participant.timeSeconds ?? null,
                updatedAt: Date.now()
            });
        }

        store[key] = list;
        saveChallengeStore(store);
    }

    // --------------------------------------------------
    // 2. СТИЛИ ПАНЕЛИ, МЕНЮ ВЫЗОВА И МОДАЛКИ
    // --------------------------------------------------

    function injectStyles() {
        if (document.getElementById('activity-session-styles')) return;

        const style = document.createElement('style');
        style.id = 'activity-session-styles';
        style.textContent = `
/* =====================================================
   ПАНЕЛЬ ЗАНЯТИЯ
   ===================================================== */

.activity-session-panel {
    box-sizing: border-box;
    width: 100%;
    margin: 14px 0 0;
    padding: 20px;
    border-radius: 20px;
    background: linear-gradient(160deg, #f8f5ff 0%, #f2f7ff 100%);
    color: #2f2a45;
    border: 1px solid #e7e0f4;
    box-shadow: 0 6px 20px rgba(110, 91, 170, 0.08);
    font-family: inherit;
    animation: panelIn .35s ease;
}

@keyframes panelIn {
    from { opacity: 0; transform: translateY(6px); }
    to   { opacity: 1; transform: translateY(0); }
}

.activity-session-panel *,
.activity-session-panel *::before,
.activity-session-panel *::after {
    box-sizing: border-box;
}

.activity-session-panel [hidden] {
    display: none !important;
}

.activity-session-panel button {
    border: 0;
    border-radius: 12px;
    padding: 13px 18px;
    font-size: 15px;
    font-weight: 600;
    cursor: pointer;
    transition: transform .15s ease, box-shadow .2s ease, background .2s ease;
}

.activity-session-panel button:active {
    transform: scale(.97);
}

.activity-session-panel button:disabled {
    opacity: .6;
    cursor: not-allowed;
}

/* --- Кнопка возврата на предыдущее состояние --- */
.session-step-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 12px;
}

.session-back-btn {
    padding: 8px 14px !important;
    font-size: 13px !important;
    background: #ffffff;
    color: #5c4ad6;
    border: 1px solid #dfd8f5 !important;
    border-radius: 999px !important;
    box-shadow: 0 2px 6px rgba(92, 74, 214, 0.08);
}

.session-back-btn:hover {
    background: #f5f2ff;
}

/* =====================================================
   СОСТОЯНИЕ 1 — ОЖИДАНИЕ
   ===================================================== */

.session-start-view {
    display: flex;
    align-items: stretch;
    gap: 10px;
    margin-top: auto;
    padding: 12px 16px;
    background: #ffffff;
    border-radius: 18px;
}

.session-start-btn {
    flex: 1 1 auto;
    min-width: 0;
    background: linear-gradient(135deg, #8b75d7, #a18be8);
    color: #fff;
    box-shadow: 0 4px 12px rgba(139, 117, 215, .25);
    letter-spacing: .2px;
}

.session-start-btn:hover {
    box-shadow: 0 6px 16px rgba(139, 117, 215, .35);
    transform: translateY(-1px);
}

.session-favorite-btn {
    display: flex;
    align-items: center;
    justify-content: center;
    flex: 0 0 52px;
    width: 52px;
    min-width: 52px;
    max-width: 52px;
    min-height: 48px;
    padding: 0 !important;
    background: #fff;
    color: #d3a43c;
    border: 1px solid #eadcae !important;
    font-size: 24px !important;
    line-height: 1;
    box-shadow: 0 3px 10px rgba(211, 164, 60, .15);
}

.session-favorite-btn:hover {
    background: #fffaf0;
    transform: translateY(-1px);
}

.session-favorite-btn.active {
    background: #fff6df;
    border-color: #e8c879 !important;
    box-shadow: 0 4px 12px rgba(232, 200, 121, .35);
}

/* --- Меню друзей и ссылки --- */
.challenge-menu-box {
    margin-top: 10px;
    padding: 14px;
    border-radius: 16px;
    background: #ffffff;
    border: 1px solid #e3daf8;
    box-shadow: 0 10px 26px rgba(72, 54, 138, 0.12);
    text-align: left;
}

.challenge-menu-box[hidden] {
    display: none !important;
}

.share-menu-title {
    font-size: 12px;
    font-weight: 700;
    color: #6d6291;
    text-transform: uppercase;
    letter-spacing: .4px;
    margin: 0 0 8px;
}

.share-friends-list {
    display: flex;
    flex-direction: column;
    gap: 6px;
}

.share-friend-btn {
    display: flex;
    align-items: center;
    justify-content: space-between;
    width: 100%;
    padding: 10px 12px !important;
    font-size: 14px !important;
    background: #f7f4ff;
    color: #2f2a45;
    border: 1px solid #e4dcf8 !important;
}

.share-friend-btn:hover {
    background: #ede6ff;
}

.share-friend-btn small {
    font-size: 12px;
    font-weight: 700;
    color: #6750dc;
}

.share-empty {
    margin: 0;
    padding: 8px 10px;
    border-radius: 10px;
    background: #faf9ff;
    color: #6d6482;
    font-size: 13px;
}

.share-menu-divider {
    height: 1px;
    background: #ece6f7;
    margin: 12px 0;
}

.share-copy-link-btn,
.share-copy-btn {
    width: 100%;
    padding: 10px 12px !important;
    font-size: 14px !important;
    background: #f2f5ff;
    color: #4838a8;
    border: 1px solid #d7dcf8 !important;
    text-align: center;
}

.share-copy-link-btn:hover,
.share-copy-btn:hover {
    background: #e6ecff;
}

.share-feedback {
    margin-top: 8px;
    padding: 8px 10px;
    border-radius: 10px;
    background: #eefaf3;
    color: #1f7a4c;
    font-size: 13px;
    font-weight: 600;
    text-align: center;
}

/* =====================================================
   СОСТОЯНИЕ 2 — АКТИВНОЕ ЗАНЯТИЕ
   ===================================================== */

.session-active-view {
    display: flex;
    flex-direction: column;
    gap: 16px;
    animation: viewIn .3s ease;
}

@keyframes viewIn {
    from { opacity: 0; transform: translateY(4px); }
    to   { opacity: 1; transform: translateY(0); }
}

.session-timer {
    position: relative;
    width: 176px;
    height: 176px;
    margin: 0 auto;
}

.session-timer-svg {
    display: block;
    width: 100%;
    height: 100%;
    transform: rotate(-90deg);
    overflow: visible;
}

.session-timer-bg,
.session-timer-progress {
    fill: none;
    stroke-width: 9;
}

.session-timer-bg {
    stroke: #e4dbf5;
}

.session-timer-progress {
    stroke: #8b75d7;
    stroke-linecap: round;
    stroke-dasharray: 283;
    stroke-dashoffset: 0;
    transition: stroke-dashoffset .3s linear, stroke .3s ease;
    filter: drop-shadow(0 2px 4px rgba(139, 117, 215, .3));
}

.session-timer.is-ending .session-timer-progress {
    animation: pulseRing 1s ease-in-out infinite;
}

@keyframes pulseRing {
    0%, 100% { filter: drop-shadow(0 2px 4px rgba(228, 93, 93, .35)); }
    50%      { filter: drop-shadow(0 4px 10px rgba(228, 93, 93, .6)); }
}

.session-timer-content {
    position: absolute;
    inset: 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 2px;
    pointer-events: none;
}

.session-time {
    font-size: 34px;
    font-weight: 800;
    line-height: 1;
    color: #2f2a45;
    font-variant-numeric: tabular-nums;
    letter-spacing: -.5px;
}

.session-timer-label {
    font-size: 12px;
    font-weight: 600;
    color: #8d85a8;
    text-transform: uppercase;
    letter-spacing: .5px;
}

.session-timer.is-ending .session-time {
    color: #d9534f;
}

.session-timer-controls {
    display: flex;
    justify-content: center;
    gap: 10px;
    flex-wrap: wrap;
}

.session-pause-btn {
    background: #ece9ff;
    color: #65549b;
    box-shadow: 0 2px 6px rgba(101, 84, 155, .1);
}

.session-pause-btn:hover {
    background: #e2ddff;
}

.session-finish-btn {
    background: midnightblue;
    color: #fff;
    box-shadow: 0 4px 12px rgba(56, 169, 130, .25);
}

.session-finish-btn:hover {
    box-shadow: 0 6px 16px rgba(56, 169, 130, .35);
    transform: translateY(-1px);
}

/* --- Чек-лист --- */

.session-checklist {
    padding: 18px;
    border-radius: 16px;
    background: rgba(255, 255, 255, .88);
    border: 1px solid #ece6f7;
}

.session-checklist h3 {
    margin: 0 0 12px;
    font-size: 16px;
    font-weight: 700;
    color: #2f2a45;
}

.session-checklist-items {
    display: flex;
    flex-direction: column;
    gap: 10px;
    max-height: clamp(180px, 38dvh, 360px);
    overflow-y: auto;
    overflow-x: hidden;
    padding-right: 6px;
}

.session-checklist-items > p {
    margin: 0;
    padding: 14px;
    border-radius: 12px;
    background: #fff;
    color: #6b6478;
    font-size: 14px;
    line-height: 1.5;
}

.session-check-item {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 12px 14px;
    margin: 0;
    border-radius: 14px;
    background: #faf9ff;
    border: 1px solid #e6e0fa;
    cursor: pointer;
    text-align: left;
    transition: background .18s ease, border-color .18s ease;
}

.session-check-item:hover {
    background: #f4f0ff;
    border-color: #c9bdf7;
}

.session-check-item input[type="checkbox"] {
    appearance: none !important;
    -webkit-appearance: none !important;
    flex: 0 0 22px !important;
    width: 22px !important;
    height: 22px !important;
    margin: 1px 0 0 !important;
    border: 2px solid #8b75d7 !important;
    border-radius: 7px !important;
    background-color: #ffffff !important;
    background-repeat: no-repeat !important;
    background-position: center !important;
    background-size: 14px 14px !important;
    cursor: pointer;
    transition: background-color .18s ease, border-color .18s ease, box-shadow .18s ease;
}

.session-check-item input[type="checkbox"]:hover {
    border-color: #5b43c9 !important;
    box-shadow: 0 0 0 3px rgba(139, 117, 215, .18);
}

.session-check-item input[type="checkbox"]:checked {
    border-color: #6750dc !important;
    background-color: #6750dc !important;
    background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 16 16' fill='none' stroke='%23ffffff' stroke-width='2.4' stroke-linecap='round' stroke-linejoin='round'%3E%3Cpath d='M3.5 8.5L6.5 11.5L12.5 4.5'/%3E%3C/svg%3E") !important;
}

.session-check-item input[type="checkbox"]::before,
.session-check-item input[type="checkbox"]::after,
.session-check-item input[type="checkbox"]:checked::before,
.session-check-item input[type="checkbox"]:checked::after {
    content: none !important;
    display: none !important;
    background: none !important;
    border: none !important;
}

.session-check-item span {
    flex: 1;
    font-size: 14px;
    line-height: 1.45;
    color: #2b1d5c;
    text-align: left;
    overflow-wrap: anywhere;
}

.session-check-item.is-completed,
.session-check-item:has(input[type="checkbox"]:checked) {
    background: #f3effd;
    border-color: #d6ccf7;
}

.session-check-item.is-completed span,
.session-check-item:has(input[type="checkbox"]:checked) span {
    color: #847aa6;
    text-decoration: line-through;
    text-decoration-thickness: 1.3px;
}

.session-checklist-progress {
    margin-top: 14px;
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 13px;
    color: #8d85a8;
    font-weight: 600;
}

.session-checklist-progress-bar {
    flex: 1;
    height: 6px;
    border-radius: 3px;
    background: #ede8f7;
    overflow: hidden;
}

.session-checklist-progress-fill {
    height: 100%;
    width: 0%;
    border-radius: 3px;
    background: linear-gradient(90deg, #8b75d7, #a18be8);
    transition: width .25s ease;
}

/* =====================================================
   СОСТОЯНИЕ 3 — РЕЗУЛЬТАТ
   ===================================================== */

.session-result-view {
    padding: 4px 2px;
    text-align: center;
    animation: viewIn .35s ease;
}

.session-result-icon {
    font-size: 52px;
    line-height: 1;
    margin-bottom: 6px;
    animation: popIn .45s cubic-bezier(.2, 1.4, .4, 1);
}

@keyframes popIn {
    0%   { transform: scale(0); opacity: 0; }
    60%  { transform: scale(1.15); opacity: 1; }
    100% { transform: scale(1); }
}

.session-result-view h3 {
    margin: 6px 0;
    color: #514276;
    font-size: 22px;
    font-weight: 800;
    line-height: 1.3;
}

.session-result-text {
    margin: 8px 0;
    color: #5f5b70;
    font-size: 14px;
    line-height: 1.5;
}

.session-result-fact {
    margin: 14px 0;
    padding: 14px 16px;
    border: 1px solid #e8e2f5;
    border-radius: 14px;
    background: #fff;
    text-align: left;
    box-shadow: 0 2px 8px rgba(110, 91, 170, .05);
}

.session-result-fact-title {
    margin-bottom: 6px;
    color: #6d5a9b;
    font-size: 13px;
    font-weight: 700;
    text-transform: uppercase;
    letter-spacing: .4px;
}

.session-result-fact-text {
    margin: 0;
    color: #514d63;
    font-size: 14px;
    line-height: 1.55;
}

.session-result-time {
    margin: 12px 0 16px;
    color: #6c6482;
    font-size: 14px;
    font-weight: 700;
}

.session-result-actions {
    display: flex;
    flex-direction: column;
    gap: 10px;
}

.session-share-result-btn {
    background: linear-gradient(135deg, #e98baa, #d77cc0);
    color: #fff;
    box-shadow: 0 4px 12px rgba(215, 124, 192, .25);
}

.session-share-result-btn:hover {
    box-shadow: 0 6px 16px rgba(215, 124, 192, .35);
    transform: translateY(-1px);
}

.session-challenge-board-btn {
    background: #ffffff;
    color: #5c4ad6;
    border: 1px solid #d9d0f2 !important;
}

.session-challenge-board-btn:hover {
    background: #f5f2ff;
}

.session-reset-btn {
    background: rgba(255, 255, 255, 0.72);
    color: #5c5178;
    border: 1px dashed #c6bce0 !important;
    font-size: 13px !important;
    padding: 10px 14px !important;
}

.session-reset-btn:hover {
    background: #ffffff;
    color: #3d3258;
}

/* =====================================================
   МОДАЛЬНОЕ ОКНО «ОБЩИЙ ВЫЗОВ»
   ===================================================== */

.challenge-modal-backdrop {
    position: fixed;
    inset: 0;
    z-index: 9999;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 16px;
    background: rgba(31, 24, 54, 0.5);
    backdrop-filter: blur(4px);
}

.challenge-modal-backdrop[hidden] {
    display: none !important;
}

.challenge-modal {
    width: 100%;
    max-width: 440px;
    padding: 24px;
    border-radius: 24px;
    background: #ffffff;
    color: #2f2a45;
    box-shadow: 0 24px 60px rgba(31, 24, 54, 0.25);
    animation: panelIn .25s ease;
}

.challenge-modal-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 14px;
}

.challenge-modal-header h3 {
    margin: 0;
    font-size: 19px;
    font-weight: 800;
}

.challenge-modal-close {
    width: 34px;
    height: 34px;
    border: 0;
    border-radius: 50%;
    background: #f3effc;
    color: #5c4ad6;
    font-size: 18px;
    cursor: pointer;
}

.challenge-table {
    display: flex;
    flex-direction: column;
    gap: 8px;
    margin: 14px 0 18px;
}

.challenge-row {
    display: grid;
    grid-template-columns: 32px 1fr auto;
    align-items: center;
    gap: 10px;
    padding: 10px 14px;
    border-radius: 14px;
    background: #f8f6ff;
    border: 1px solid #ece7fa;
    font-size: 14px;
}

.challenge-row.is-me {
    background: linear-gradient(135deg, #efe9ff, #e8f3ff);
    border-color: #c9bcf0;
    font-weight: 700;
}

.challenge-copy-btn {
    width: 100%;
    padding: 13px 16px;
    border: 0;
    border-radius: 12px;
    background: linear-gradient(135deg, #8b75d7, #a18be8);
    color: #fff;
    font-weight: 700;
    cursor: pointer;
}

/* =====================================================
   СОСТОЯНИЯ КАРТОЧКИ — ЕДИНЫЙ ФОН И ЗАГОЛОВОК
   ===================================================== */

.swipe-card > .activity-card {
    flex: 1 1 auto;
    min-height: 0;
    overflow-y: auto;
    overflow-x: hidden;
    padding-bottom: 16px;
}

.swipe-card > .activity-session-panel {
    position: relative !important;
    inset: auto !important;
    transform: none !important;
    flex: 0 0 auto !important;
    margin-top: 12px !important;
    z-index: 2;
}

.swipe-card.session-active-mode,
.swipe-card.session-result-mode {
    display: flex !important;
    flex-direction: column !important;
    justify-content: flex-start !important;
    overflow: hidden;
    background: linear-gradient(180deg, #f7f4ff 0%, #efeaff 55%, #e8e1fc 100%) !important;
}

.swipe-card.session-active-mode .activity-card,
.swipe-card.session-result-mode .activity-card {
    flex: 0 0 auto !important;
    height: auto !important;
    min-height: 0 !important;
    padding-bottom: 0 !important;
    margin-bottom: 0 !important;
    background: transparent !important;
    box-shadow: none !important;
    border: none !important;
}

.swipe-card.session-active-mode .activity-card > *,
.swipe-card.session-result-mode .activity-card > * {
    display: none !important;
}

.swipe-card.session-active-mode > .activity-session-panel,
.swipe-card.session-result-mode > .activity-session-panel {
    display: flex !important;
    flex-direction: column !important;
    flex: 1 1 auto !important;
    min-height: 0 !important;
    margin-top: 8px !important;
    padding-top: 6px;
    background: transparent !important;
    border: none !important;
    box-shadow: none !important;
    overflow: hidden;
}

.swipe-card.session-active-mode .session-active-view,
.swipe-card.session-result-mode .session-result-view {
    flex: 1 1 auto;
    min-height: 0;
    overflow-y: auto;
    overflow-x: hidden;
    padding-right: 4px;
    -webkit-overflow-scrolling: touch;
    background: transparent !important;
    border: none !important;
    box-shadow: none !important;
}

/* Единый заголовок карточки во всех состояниях */
.activity-card .card-header,
.activity-card .activity-header,
.activity-card > header {
    display: flex !important;
    flex-direction: column !important;
    align-items: center !important;
    justify-content: center !important;
    text-align: center !important;
    border-bottom: none !important;
}

.activity-card h2,
.swipe-card.session-active-mode .activity-card > h2,
.swipe-card.session-result-mode .activity-card > h2 {
    display: block !important;
    width: fit-content !important;
    max-width: calc(100% - 24px) !important;
    margin: 0 auto 16px !important;
    padding: 12px 26px !important;
    border-radius: 22px !important;
    border: 2px solid rgba(114, 100, 230, 0.34) !important;
    background: linear-gradient(135deg, rgba(255, 255, 255, 0.96), rgba(243, 238, 255, 0.9)) !important;
    box-shadow:
        0 10px 24px rgba(91, 67, 201, 0.12),
        inset 0 0 0 1px rgba(255, 255, 255, 0.7) !important;
    color: #2b1d5c !important;
    font-size: 22px !important;
    line-height: 1.35 !important;
    text-align: center !important;
    opacity: 1 !important;
    visibility: visible !important;
}

.activity-card h2::before,
.activity-card h2::after {
    content: none !important;
}

/* Аккуратный скроллбар */
.activity-card::-webkit-scrollbar,
.session-active-view::-webkit-scrollbar,
.session-checklist-items::-webkit-scrollbar {
    width: 6px;
}

.activity-card::-webkit-scrollbar-thumb,
.session-active-view::-webkit-scrollbar-thumb,
.session-checklist-items::-webkit-scrollbar-thumb {
    background: rgba(114, 100, 230, 0.28);
    border-radius: 999px;
}

.activity-card::-webkit-scrollbar-track,
.session-active-view::-webkit-scrollbar-track,
.session-checklist-items::-webkit-scrollbar-track {
    background: transparent;
}

/* Фиксированный рамный размер для .activity-image без обрезки и наложений */
.activity-card .activity-image {
    position: relative;
    z-index: 1;
    display: flex !important;
    align-items: center !important;
    justify-content: center !important;
    width: 100% !important;
    max-width: 100% !important;
    height: 280px !important;
    min-height: 280px !important;
    max-height: 280px !important;
    margin: 12px 0 16px !important;
    padding: 8px !important;
    border-radius: 18px;
    background: rgba(255, 255, 255, 0.55);
    overflow: hidden !important;
}

.activity-card .activity-image img {
    display: block !important;
    width: auto !important;
    height: auto !important;
    max-width: 100% !important;
    max-height: 100% !important;
    margin: 0 auto !important;
    object-fit: contain !important;
    object-position: center !important;
    border-radius: 12px;
}

/* Плашка «12 минут · Дома» всегда поверх и в нормальном потоке */
.activity-card .activity-info {
    position: relative;
    z-index: 2;
    clear: both;
}

.activity-card:not(.session-active-mode):not(.session-result-mode) {
    overflow: visible;
    height: auto;
    max-height: none;
}

.activity-card:not(.session-active-mode):not(.session-result-mode) .activity-instructions,
.activity-card:not(.session-active-mode):not(.session-result-mode) .instructions,
.activity-card:not(.session-active-mode):not(.session-result-mode) [data-instructions] {
    display: block !important;
    visibility: visible !important;
    opacity: 1 !important;
    position: relative;
    z-index: 2;
}

/* =====================================================
   МОБИЛЬНАЯ АДАПТАЦИЯ
   ===================================================== */

@media (max-width: 600px) {
    .activity-session-panel {
        padding: 16px;
        margin-top: 10px;
        border-radius: 16px;
    }

    .session-timer {
        width: 150px;
        height: 150px;
    }

    .session-time {
        font-size: 28px;
    }

    .session-start-btn {
        padding: 12px 14px;
        font-size: 14px;
    }

    .session-favorite-btn {
        flex-basis: 48px;
        width: 48px;
        min-width: 48px;
        max-width: 48px;
        min-height: 44px;
    }

    .session-checklist {
        padding: 14px;
    }

    .session-check-item {
        padding: 10px 12px;
    }

    .session-result-icon {
        font-size: 46px;
    }

    .session-result-view h3 {
        font-size: 19px;
    }

    .activity-card h2,
    .swipe-card.session-active-mode .activity-card > h2,
    .swipe-card.session-result-mode .activity-card > h2 {
        font-size: 19px !important;
        padding: 10px 20px !important;
    }
    
  
}
`;
        document.head.appendChild(style);
    }

    // --------------------------------------------------
    // 3. МОДАЛЬНОЕ ОКНО ОБЩЕГО ВЫЗОВА
    // --------------------------------------------------

    function ensureChallengeModal() {
        let backdrop = document.getElementById('challenge-modal-backdrop');
        if (backdrop) return backdrop;

        backdrop = document.createElement('div');
        backdrop.id = 'challenge-modal-backdrop';
        backdrop.className = 'challenge-modal-backdrop';
        backdrop.hidden = true;
        backdrop.innerHTML = `
            <div class="challenge-modal" role="dialog" aria-modal="true" aria-label="Общий вызов">
                <div class="challenge-modal-header">
                    <h3>🏆 Общий вызов</h3>
                    <button type="button" class="challenge-modal-close" aria-label="Закрыть">×</button>
                </div>
                <p id="challenge-modal-subtitle" style="margin:0;color:#6c6482;font-size:14px;"></p>
                <div class="challenge-table" id="challenge-modal-table"></div>
                <button type="button" class="challenge-copy-btn" id="challenge-copy-link-btn">🔗 Скопировать ссылку на вызов</button>
            </div>
        `;
        document.body.appendChild(backdrop);

        backdrop.addEventListener('click', (e) => {
            if (e.target === backdrop) backdrop.hidden = true;
        });
        backdrop.querySelector('.challenge-modal-close').addEventListener('click', () => {
            backdrop.hidden = true;
        });

        return backdrop;
    }

    function openChallengeModal(card) {
        const backdrop = ensureChallengeModal();
        const title = card.querySelector('h2, h3')?.textContent?.trim() || 'Занятие';
        const subtitle = backdrop.querySelector('#challenge-modal-subtitle');
        const table = backdrop.querySelector('#challenge-modal-table');
        const copyBtn = backdrop.querySelector('#challenge-copy-link-btn');

        subtitle.textContent = `Сравнение результатов по заданию «${title}»`;

        const activityId = getActivityId(card);
        const myName = getCurrentUsername();
        const myTime = lastSpentSeconds > 0 ? lastSpentSeconds : null;
        const normalizedMyName = myName.trim().toLowerCase();

        const store = loadChallengeStore();
        const savedList = activityId && Array.isArray(store[String(activityId)])
            ? store[String(activityId)]
            : [];

        const byName = new Map();

        savedList.forEach(item => {
            const norm = item.name.trim().toLowerCase();
            byName.set(norm, {
                name: item.name,
                timeSeconds: item.timeSeconds ?? null,
                me: norm === normalizedMyName && myName !== 'Вы'
            });
        });

        const myKey = myName === 'Вы' ? '__guest_me__' : normalizedMyName;
        const existingMe = byName.get(myKey);
        byName.set(myKey, {
            name: `${myName} (вы)`,
            timeSeconds: myTime ?? existingMe?.timeSeconds ?? null,
            me: true
        });

        if (
            incomingChallenge &&
            (!incomingChallenge.activityId || incomingChallenge.activityId === String(activityId))
        ) {
            const challKey = incomingChallenge.name.trim().toLowerCase();
            const isSameAsMe = challKey === normalizedMyName && myName !== 'Вы';
            if (!isSameAsMe && !byName.has(challKey)) {
                byName.set(challKey, {
                    name: incomingChallenge.name,
                    timeSeconds: incomingChallenge.time > 0 ? incomingChallenge.time : null,
                    me: false
                });
            }
        }

        const participants = Array.from(byName.values());

        participants.sort((a, b) => {
            if (a.timeSeconds == null && b.timeSeconds == null) return 0;
            if (a.timeSeconds == null) return 1;
            if (b.timeSeconds == null) return -1;
            return a.timeSeconds - b.timeSeconds;
        });

        table.innerHTML = participants.map((p, idx) => `
            <div class="challenge-row ${p.me ? 'is-me' : ''}">
                <span>#${idx + 1}</span>
                <span>${escapeHtml(p.name)}</span>
                <span>⏱ ${p.timeSeconds != null ? formatTime(p.timeSeconds) : '—'}</span>
            </div>
        `).join('');

        copyBtn.onclick = async () => {
            const url = getShareUrl(card);
            if (!url) return;
            const ok = await copyText(url);
            copyBtn.textContent = ok ? '✓ Ссылка скопирована!' : 'Не удалось скопировать';
            setTimeout(() => {
                copyBtn.textContent = '🔗 Скопировать ссылку на вызов';
            }, 2000);
        };

        backdrop.hidden = false;
    }

    // --------------------------------------------------
    // 4. СОЗДАНИЕ ИНТЕРФЕЙСА ЗАНЯТИЯ
    // --------------------------------------------------

    function getFriendsData() {
        const el = document.getElementById('friends-data');
        if (!el) return [];
        try {
            const parsed = JSON.parse(el.textContent || '[]');
            return Array.isArray(parsed) ? parsed : [];
        } catch (_) {
            return [];
        }
    }

    function getFriendLabel(friend) {
        return friend?.name || friend?.displayName || friend?.username || 'Друг';
    }

    function buildFriendsAndLinkContent(activityId, activityTitle, includeFeedback = true) {
        const friends = isAuthenticated() ? getFriendsData() : [];

        const friendsBlock = friends.length > 0
            ? `<div class="share-menu-title">Выбрать друга</div>
               <div class="share-friends-list">
                   ${friends.map(friend => `
                       <button type="button"
                               class="share-friend-btn"
                               data-friend-id="${escapeHtml(friend.id)}"
                               data-activity-id="${escapeHtml(activityId)}"
                               data-activity-title="${escapeHtml(activityTitle)}">
                           <span>${escapeHtml(getFriendLabel(friend))}</span>
                           <small>Вызов</small>
                       </button>
                   `).join('')}
               </div>`
            : `<div class="share-menu-title">Выбрать друга</div>
               <p class="share-empty">
                   ${isAuthenticated()
                ? 'Список друзей пока пуст — добавь по ссылке в кабинете.'
                : 'Войдите, чтобы бросать вызовы друзьям.'}
               </p>`;

        const linkBlock = `
            <div class="share-menu-divider"></div>
            <div class="share-menu-title">Или отправь ссылку</div>
            <button type="button"
                    class="share-copy-link-btn"
                    data-activity-id="${escapeHtml(activityId)}">
                🔗 Скопировать ссылку
            </button>
            ${includeFeedback ? '<div class="share-feedback" hidden></div>' : ''}
        `;

        return friendsBlock + linkBlock;
    }

    function bindFriendAndLinkEvents(root, card) {
        root.querySelectorAll('.share-friend-btn').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                sendChallengeToFriend(btn, card);
            });
        });

        root.querySelectorAll('.share-copy-link-btn, .share-copy-btn').forEach(btn => {
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                copyActivityShareLink(btn, card);
            });
        });
    }

    function createSessionInterface(card) {
        if (card.querySelector('.activity-session-panel')) return;

        const activityCard = card.querySelector('.activity-card');
        if (!activityCard) return;

        const activityId = getActivityId(card) || '';
        const activityTitle = activityCard.querySelector('h2')?.textContent?.trim() || 'Активность';

        const panel = document.createElement('div');
        panel.className = 'activity-session-panel';

        panel.innerHTML = `
            <div class="session-start-view">
                <button type="button" class="session-start-btn">
                    ▶ Начать занятие
                </button>
                <button type="button" class="session-favorite-btn"
                        title="Добавить в избранное"
                        aria-label="Добавить в избранное">
                    ☆
                </button>
                <div class="share-wrapper"
                     data-activity-id="${escapeHtml(activityId)}"
                     data-activity-title="${escapeHtml(activityTitle)}">
                    <button type="button"
                            class="share-arrow-btn"
                            title="Поделиться"
                            aria-label="Поделиться">
                        ↗
                    </button>
                    <div class="share-popover" hidden>
                        ${buildFriendsAndLinkContent(activityId, activityTitle, true)}
                    </div>
                </div>
            </div>

            <div class="session-active-view" hidden>
                <div class="session-step-header">
                    <button type="button" class="session-back-btn" data-back-to="waiting">← Назад</button>
                </div>

                <div class="session-timer">
                    <svg class="session-timer-svg" viewBox="0 0 100 100">
                        <circle class="session-timer-bg" cx="50" cy="50" r="45"></circle>
                        <circle class="session-timer-progress" cx="50" cy="50" r="45"></circle>
                    </svg>
                    <div class="session-timer-content">
                        <div class="session-time">30:00</div>
                        <div class="session-timer-label">Осталось</div>
                    </div>
                </div>

                <div class="session-timer-controls">
                    <button type="button" class="session-pause-btn">⏸ Пауза</button>
                    <button type="button" class="session-finish-btn">✓ Готово</button>
                </div>

                <div class="session-checklist">
                    <h3>📝 Ваш план занятия</h3>
                    <div class="session-checklist-items"></div>
                    <div class="session-checklist-progress">
                        <span>0</span> из <span>0</span>
                        <div class="session-checklist-progress-bar">
                            <div class="session-checklist-progress-fill"></div>
                        </div>
                    </div>
                </div>
            </div>

            <div class="session-result-view" hidden>
                <div class="session-step-header">
                    <button type="button" class="session-back-btn" data-back-to="active">← Назад</button>
                </div>

                <div class="session-result-icon">🎉</div>
                <h3>Занятие завершено!</h3>
                <p class="session-result-text">Отличная работа! Вы нашли время для себя.</p>
                <div class="session-result-fact" hidden>
                    <div class="session-result-fact-title">🤓 Интересный факт</div>
                    <p class="session-result-fact-text"></p>
                </div>
                <div class="session-result-time"></div>

                <div class="session-result-actions">
                    <button type="button" class="session-share-result-btn">📣 Вызов другу</button>
                    <div class="challenge-menu-box result-challenge-menu" hidden>
                        ${buildFriendsAndLinkContent(activityId, activityTitle, true)}
                    </div>
                    <button type="button" class="session-challenge-board-btn">🏆 Общий вызов — сравнить результаты</button>
                    <button type="button" class="session-reset-btn">↺ Сбросить результат</button>
                </div>
            </div>
        `;

        card.appendChild(panel);

        panel.querySelector('.session-start-btn')
            .addEventListener('click', () => startActivity(card));
        panel.querySelector('.session-pause-btn')
            .addEventListener('click', () => togglePause(card));
        panel.querySelector('.session-finish-btn')
            .addEventListener('click', () => finishActivity(card));
        panel.querySelector('.session-share-result-btn')
            .addEventListener('click', (e) => {
                e.stopPropagation();
                toggleResultChallengeMenu(card);
            });
        panel.querySelector('.session-challenge-board-btn')
            .addEventListener('click', () => openChallengeModal(card));
        panel.querySelector('.session-reset-btn')
            .addEventListener('click', () => resetSession(card));

        panel.querySelector('.share-arrow-btn')
            ?.addEventListener('click', (e) => {
                e.stopPropagation();
                toggleShareMenu(e.currentTarget);
            });

        bindFriendAndLinkEvents(panel, card);

        panel.querySelectorAll('.session-back-btn').forEach(btn => {
            btn.addEventListener('click', () => {
                if (btn.dataset.backTo === 'waiting') {
                    returnToWaiting(card);
                } else if (btn.dataset.backTo === 'active') {
                    returnToActive(card);
                }
            });
        });

        const favoriteBtn = panel.querySelector('.session-favorite-btn');
        favoriteBtn.addEventListener('click', () => {
            if (!isAuthenticated()) {
                const message = card.querySelector('.auth-message');
                if (message) {
                    message.classList.add('show');
                    setTimeout(() => message.classList.remove('show'), 4000);
                }
                return;
            }

            const favActivityId = getActivityId(card);
            if (!favActivityId) return;

            const csrf = getCsrf();
            favoriteBtn.disabled = true;

            fetch(`/activity/${favActivityId}/toggle-favorite`, {
                method: 'POST',
                headers: {
                    'X-Requested-With': 'XMLHttpRequest',
                    'X-CSRF-TOKEN': csrf,
                    'Content-Type': 'application/x-www-form-urlencoded'
                },
                body: `${csrfParam()}=${encodeURIComponent(csrf)}`
            })
                .then(r => r.text())
                .then(text => {
                    if (text === 'FAVORITED') {
                        favoriteBtn.textContent = '⭐';
                        favoriteBtn.classList.add('active');
                        favoriteBtn.title = 'Убрать из избранного';
                    } else if (text === 'UNFAVORITED') {
                        favoriteBtn.textContent = '☆';
                        favoriteBtn.classList.remove('active');
                        favoriteBtn.title = 'Добавить в избранное';
                    }
                })
                .catch(err => console.error('Ошибка избранного:', err))
                .finally(() => {
                    favoriteBtn.disabled = false;
                });
        });

        const isFav = card.dataset.favorite === 'true';
        favoriteBtn.textContent = isFav ? '⭐' : '☆';
        favoriteBtn.classList.toggle('active', isFav);
        favoriteBtn.title = isFav ? 'Убрать из избранного' : 'Добавить в избранное';

        const instructions = getInstructions(card);
        const list = panel.querySelector('.session-checklist-items');

        if (!list.dataset.boundChange) {
            list.dataset.boundChange = 'true';
            list.addEventListener('change', (e) => {
                const checkbox = e.target.closest('input[type="checkbox"]');
                if (!checkbox) return;
                const item = checkbox.closest('.session-check-item');
                if (item) item.classList.toggle('is-completed', checkbox.checked);
                updateChecklistForCard(card);
            });
        }

        if (instructions.length === 0) {
            list.innerHTML = `<p>Выполняйте задание, следуя инструкции в карточке.</p>`;
        } else {
            instructions.forEach((instruction, index) => {
                const label = document.createElement('label');
                label.className = 'session-check-item';

                const checkbox = document.createElement('input');
                checkbox.type = 'checkbox';
                checkbox.dataset.index = index;

                const span = document.createElement('span');
                span.textContent = instruction;

                label.appendChild(checkbox);
                label.appendChild(span);
                list.appendChild(label);
            });
        }

        updateChecklistForCard(card);
    }

    function updateChecklistForCard(card) {
        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        const checkboxes = panel.querySelectorAll('.session-check-item input[type="checkbox"]');
        const done = Array.from(checkboxes).filter(i => i.checked).length;
        const total = checkboxes.length;

        const spans = panel.querySelectorAll('.session-checklist-progress span');
        if (spans.length === 2) {
            spans[0].textContent = done;
            spans[1].textContent = total;
        }

        const fill = panel.querySelector('.session-checklist-progress-fill');
        if (fill) {
            const percent = total > 0 ? (done / total) * 100 : 0;
            fill.style.width = `${percent}%`;
        }
    }

    // --------------------------------------------------
    // 5. ПЕРЕХОДЫ МЕЖДУ СОСТОЯНИЯМИ
    // --------------------------------------------------

    function startActivity(card) {
        if (isActivityActive) return;

        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        const duration = getDuration(card);
        remainingTime = duration * 60;
        isPaused = false;
        isActivityActive = true;

        card.dataset.sessionState = states.ACTIVE;
        card.classList.remove('session-result-mode');
        card.classList.add('session-active-mode');

        panel.querySelector('.session-start-view').hidden = true;
        panel.querySelector('.session-active-view').hidden = false;
        panel.querySelector('.session-result-view').hidden = true;
        panel.querySelector('.session-pause-btn').textContent = '⏸ Пауза';

        updateTimer(card);
        startTimerLoop(card);
        hideStack(card);
    }

    function returnToWaiting(card) {
        clearInterval(timerInterval);
        timerInterval = null;
        isActivityActive = false;
        isPaused = false;

        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        card.dataset.sessionState = states.WAITING;
        card.classList.remove('session-active-mode', 'session-result-mode');

        panel.querySelector('.session-start-view').hidden = false;
        panel.querySelector('.session-active-view').hidden = true;
        panel.querySelector('.session-result-view').hidden = true;

        applyStackStyles();
    }

    function returnToActive(card) {
        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        isActivityActive = true;
        isPaused = true;

        card.dataset.sessionState = states.ACTIVE;
        card.classList.remove('session-result-mode');
        card.classList.add('session-active-mode');

        panel.querySelector('.session-start-view').hidden = true;
        panel.querySelector('.session-active-view').hidden = false;
        panel.querySelector('.session-result-view').hidden = true;
        panel.querySelector('.session-pause-btn').textContent = '▶ Продолжить';

        updateTimer(card);
        hideStack(card);
    }

    function resetSession(card) {
        clearInterval(timerInterval);
        timerInterval = null;
        isActivityActive = false;
        isPaused = false;
        remainingTime = getDuration(card) * 60;
        lastSpentSeconds = 0;

        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        panel.querySelectorAll('.session-check-item').forEach(item => {
            item.classList.remove('is-completed');
            const cb = item.querySelector('input[type="checkbox"]');
            if (cb) cb.checked = false;
        });
        updateChecklistForCard(card);
        updateTimer(card);

        const resultMenu = panel.querySelector('.result-challenge-menu');
        if (resultMenu) resultMenu.hidden = true;

        card.dataset.sessionState = states.WAITING;
        card.classList.remove('session-active-mode', 'session-result-mode');

        panel.querySelector('.session-start-view').hidden = false;
        panel.querySelector('.session-active-view').hidden = true;
        panel.querySelector('.session-result-view').hidden = true;

        applyStackStyles();
    }

    function startTimerLoop(card) {
        clearInterval(timerInterval);
        endTime = Date.now() + remainingTime * 1000;

        timerInterval = setInterval(() => {
            if (isPaused) return;
            remainingTime = Math.max(0, Math.ceil((endTime - Date.now()) / 1000));
            updateTimer(card);
            if (remainingTime <= 0) {
                finishActivity(card, true);
            }
        }, 250);
    }

    function updateTimer(card) {
        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        const timeElement = panel.querySelector('.session-time');
        const progress = panel.querySelector('.session-timer-progress');
        const timerBox = panel.querySelector('.session-timer');
        if (!timeElement || !progress) return;

        const total = getDuration(card) * 60;
        timeElement.textContent = formatTime(remainingTime);

        const ratio = total > 0 ? remainingTime / total : 0;
        progress.style.strokeDashoffset = CIRCLE_LENGTH * (1 - ratio);

        const ending = remainingTime <= 60;
        progress.style.stroke = ending ? '#e45d5d' : '#8b75d7';
        if (timerBox) timerBox.classList.toggle('is-ending', ending);
    }

    function togglePause(card) {
        if (!isActivityActive || !card) return;
        const panel = card.querySelector('.activity-session-panel');
        const pauseBtn = panel?.querySelector('.session-pause-btn');
        if (!pauseBtn) return;

        if (!isPaused) {
            remainingTime = Math.max(0, Math.ceil((endTime - Date.now()) / 1000));
            isPaused = true;
            pauseBtn.textContent = '▶ Продолжить';
        } else {
            isPaused = false;
            startTimerLoop(card);
            pauseBtn.textContent = '⏸ Пауза';
        }
        updateTimer(card);
    }

    function finishActivity(card, byTimer = false) {
        if (!isActivityActive) return;

        if (!byTimer && !isPaused) {
            remainingTime = Math.max(0, Math.ceil((endTime - Date.now()) / 1000));
        }

        clearInterval(timerInterval);
        timerInterval = null;
        isActivityActive = false;
        isPaused = false;

        const panel = card.querySelector('.activity-session-panel');
        if (!panel) return;

        const fact = getInterestingFact(card);
        const factBlock = panel.querySelector('.session-result-fact');
        const factText = panel.querySelector('.session-result-fact-text');

        if (fact && factBlock && factText) {
            factText.textContent = fact;
            factBlock.hidden = false;
        } else if (factBlock) {
            factBlock.hidden = true;
        }

        panel.querySelector('.session-active-view').hidden = true;
        panel.querySelector('.session-result-view').hidden = false;

        card.dataset.sessionState = states.RESULT;
        card.classList.remove('session-active-mode');
        card.classList.add('session-result-mode');

        const total = getDuration(card) * 60;
        lastSpentSeconds = Math.max(0, total - remainingTime);

        const activityId = getActivityId(card);
        if (activityId) {
            upsertChallengeParticipant(activityId, {
                name: getCurrentUsername(),
                timeSeconds: lastSpentSeconds
            });
        }

        panel.querySelector('.session-result-time').textContent = byTimer
            ? '⏱ Время занятия истекло.'
            : `⏱ Время занятия: ${formatTime(lastSpentSeconds)}.`;

        panel.querySelector('.session-result-text').textContent = byTimer
            ? 'Время вышло! Вы отлично поработали.'
            : 'Отличная работа! Вы нашли время для себя.';

        markCompleted(card);
        hideStack(card);
    }

    function hideStack(activeCardEl) {
        cards.forEach(c => {
            if (c !== activeCardEl) {
                c.style.display = 'none';
                c.style.opacity = '0';
                c.style.pointerEvents = 'none';
            }
        });
    }

    function markCompleted(card) {
        if (!isAuthenticated()) return;
        const activityId = getActivityId(card);
        if (!activityId) return;
        const csrf = getCsrf();

        fetch(`/activity/${activityId}/toggle-complete`, {
            method: 'POST',
            headers: {
                'X-Requested-With': 'XMLHttpRequest',
                'X-CSRF-TOKEN': csrf,
                'Content-Type': 'application/x-www-form-urlencoded'
            },
            body: `${csrfParam()}=${encodeURIComponent(csrf)}`
        }).catch(err => console.error('Ошибка отметки выполнения:', err));
    }

    // --------------------------------------------------
    // 6. ВЫЗОВ ДРУГУ
    // --------------------------------------------------

    function getShareUrl(card) {
        const id = getActivityId(card);
        const url = new URL(window.location.href);
        if (id) {
            url.searchParams.set('challengeActivity', id);
            url.searchParams.set('challenger', getCurrentUsername());

            if (lastSpentSeconds > 0) {
                url.searchParams.set('challengerTime', String(lastSpentSeconds));
            }

            url.hash = `activity-${id}`;
        }
        return url.toString();
    }

    function toggleResultChallengeMenu(card) {
        const menu = card.querySelector('.result-challenge-menu');
        if (!menu) return;
        menu.hidden = !menu.hidden;
    }

    async function shareActivity(card) {
        toggleResultChallengeMenu(card);
    }

    // --------------------------------------------------
    // 7. РАСКЛАДКА КАРТОЧЕК И СВАЙПЫ
    // --------------------------------------------------

    function applyStackStyles() {
        activeCard = null;

        cards.forEach((card, index) => {
            const offset = index - currentIndex;

            card.style.display = 'none';
            card.style.filter = 'none';
            card.style.pointerEvents = 'none';
            card.style.opacity = '1';
            card.style.transform = '';
            card.classList.remove('swiped-left', 'swiped-right');

            if (offset !== 0) {
                card.classList.remove('session-active-mode', 'session-result-mode');
                card.dataset.sessionState = states.WAITING;
                const panel = card.querySelector('.activity-session-panel');
                if (panel) {
                    panel.querySelector('.session-start-view').hidden = false;
                    panel.querySelector('.session-active-view').hidden = true;
                    panel.querySelector('.session-result-view').hidden = true;
                }
            }

            if (offset === 0) {
                card.style.display = 'flex';
                card.style.flexDirection = 'column';
                card.style.zIndex = 100;
                card.style.transform = 'scale(1) translateY(0)';
                card.style.opacity = '1';
                card.style.pointerEvents = 'auto';
                activeCard = card;
            } else if (offset > 0 && offset <= 2) {
                card.style.display = 'flex';
                card.style.flexDirection = 'column';
                card.style.zIndex = 100 - offset;
                card.style.transform = `scale(${1 - offset * 0.05}) translateY(${offset * 15}px)`;
                card.style.opacity = 1 - offset * 0.15;
            }
        });
    }

    function startDrag(e) {
        if (isActivityActive || !activeCard) return;
        if (e.target.closest('button, form, a, input, label, textarea, .activity-session-panel, .challenge-modal-backdrop')) {
            return;
        }
        isDragging = true;
        isClick = true;
        startX = e.type === 'touchstart' ? e.touches[0].clientX : e.clientX;
        activeCard.style.transition = 'none';
    }

    function drag(e) {
        if (isActivityActive || !isDragging || !activeCard) return;
        const clientX = e.type === 'touchmove' ? e.touches[0].clientX : e.clientX;
        currentX = clientX - startX;
        if (Math.abs(currentX) > 5) isClick = false;
        activeCard.style.transform = `translateX(${currentX}px) rotate(${currentX * 0.05}deg)`;
    }

    function endDrag() {
        if (isActivityActive || !isDragging || !activeCard) {
            isDragging = false;
            return;
        }
        isDragging = false;
        const card = activeCard;
        card.style.transition = 'transform 0.3s ease, opacity 0.3s ease';

        if (isClick) {
            card.style.transform = '';
            currentX = 0;
            return;
        }

        if (currentX > 100) {
            card.classList.add('swiped-right');
            setTimeout(() => {
                card.style.pointerEvents = 'none';
                currentIndex++;
                if (currentIndex < cards.length) {
                    applyStackStyles();
                } else {
                    container.style.display = 'none';
                    if (emptyState) emptyState.style.display = 'block';
                    if (navBackBtn) navBackBtn.style.display = 'none';
                }
            }, 300);
        } else if (currentX < -100 && currentIndex > 0) {
            card.classList.add('swiped-left');
            setTimeout(() => {
                card.classList.remove('swiped-left');
                currentIndex--;
                if (emptyState) emptyState.style.display = 'none';
                if (navBackBtn) navBackBtn.style.display = 'block';
                container.style.display = 'block';
                applyStackStyles();
            }, 300);
        } else {
            card.style.transform = '';
            applyStackStyles();
        }
    }

    function toggleShareMenu(btn) {
        const wrapper = btn.closest('.share-wrapper');
        const popover = wrapper?.querySelector('.share-popover');
        if (!popover) return;

        document.querySelectorAll('.share-popover').forEach((el) => {
            if (el !== popover) el.hidden = true;
        });

        popover.hidden = !popover.hidden;
    }

    document.addEventListener('click', (e) => {
        if (!e.target.closest('.share-wrapper')) {
            document.querySelectorAll('.share-popover').forEach((el) => {
                el.hidden = true;
            });
        }
    });

    async function copyActivityShareLink(btn, explicitCard = null) {
        const card = explicitCard || btn.closest('.swipe-card');
        const wrapper = btn.closest('.share-wrapper');
        const box = btn.closest('.challenge-menu-box');
        const activityId = btn.dataset.activityId
            || wrapper?.dataset.activityId
            || (card ? getActivityId(card) : '');

        const url = getShareUrl(card) || (activityId
            ? `${window.location.origin}/#activity-${activityId}`
            : window.location.href);

        const ok = await copyText(url);
        if (wrapper) {
            showShareFeedback(wrapper, ok ? 'Ссылка скопирована!' : 'Не удалось скопировать');
        } else if (box) {
            showBoxFeedback(box, ok ? 'Ссылка скопирована!' : 'Не удалось скопировать');
        }
    }

    async function sendChallengeToFriend(btn, explicitCard = null) {
        const card = explicitCard || btn.closest('.swipe-card');
        const wrapper = btn.closest('.share-wrapper');
        const box = btn.closest('.challenge-menu-box');
        const friendId = btn.dataset.friendId;

        const activityId =
            btn.dataset.activityId ||
            wrapper?.dataset.activityId ||
            card?.dataset.activityId ||
            (card ? getActivityId(card) : '');

        const activityTitle =
            btn.dataset.activityTitle ||
            wrapper?.dataset.activityTitle ||
            card?.querySelector('h2')?.textContent?.trim() ||
            'Активность';

        const notify = (msg) => {
            if (wrapper) showShareFeedback(wrapper, msg);
            else if (box) showBoxFeedback(box, msg);
        };

        if (!friendId || !activityId) {
            notify('Не удалось определить занятие.');
            return;
        }

        const csrfToken = getCsrf();
        const csrfHeader = document.querySelector('meta[name="_csrf_header"]')?.content || 'X-CSRF-TOKEN';

        const params = new URLSearchParams({
            friendId: String(friendId),
            activityId: String(activityId),
            activityTitle: String(activityTitle)
        });

        btn.disabled = true;
        try {
            const res = await fetch('/friends/challenges/send', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    ...(csrfToken ? { [csrfHeader]: csrfToken } : {})
                },
                body: params.toString()
            });

            notify(res.ok ? 'Вызов отправлен другу!' : 'Не удалось отправить вызов.');
        } catch (_) {
            notify('Ошибка сети при отправке вызова.');
        } finally {
            btn.disabled = false;
        }
    }

    function showShareFeedback(wrapper, text) {
        const box = wrapper?.querySelector('.share-feedback');
        if (!box) return;
        box.textContent = text;
        box.hidden = false;
        setTimeout(() => { box.hidden = true; }, 2000);
    }

    function showBoxFeedback(menuBox, text) {
        let feedback = menuBox.querySelector('.share-feedback');
        if (!feedback) {
            feedback = document.createElement('div');
            feedback.className = 'share-feedback';
            menuBox.appendChild(feedback);
        }
        feedback.textContent = text;
        feedback.hidden = false;
        setTimeout(() => { feedback.hidden = true; }, 2000);
    }

    // --------------------------------------------------
    // 8. ИНИЦИАЛИЗАЦИЯ
    // --------------------------------------------------

    const incomingChallenge = getIncomingChallenge();
    if (incomingChallenge?.activityId) {
        upsertChallengeParticipant(incomingChallenge.activityId, {
            name: incomingChallenge.name,
            timeSeconds: incomingChallenge.time > 0 ? incomingChallenge.time : null
        });
    }

    injectStyles();
    cards.forEach(createSessionInterface);

    const hashMatch = window.location.hash.match(/^#activity-(\d+)$/);
    const targetActivityId = hashMatch?.[1] || incomingChallenge?.activityId;
    if (targetActivityId) {
        const targetIndex = cards.findIndex(card => getActivityId(card) === String(targetActivityId));
        if (targetIndex !== -1) currentIndex = targetIndex;
    }

    if (cards.length > 0) {
        applyStackStyles();
        if (emptyState) emptyState.style.display = 'none';
        if (navBackBtn) navBackBtn.style.display = 'block';
        container.style.display = 'block';
    } else {
        if (emptyState) emptyState.style.display = 'block';
        if (navBackBtn) navBackBtn.style.display = 'none';
        container.style.display = 'none';
    }

    document.addEventListener('mousedown', startDrag);
    document.addEventListener('touchstart', startDrag, { passive: true });
    document.addEventListener('mousemove', drag);
    document.addEventListener('touchmove', drag, { passive: true });
    document.addEventListener('mouseup', endDrag);
    document.addEventListener('touchend', endDrag);
    document.addEventListener('touchcancel', endDrag);

    if (document.activeElement && document.activeElement !== document.body) {
        document.activeElement.blur();
    }

    window.toggleShareMenu = toggleShareMenu;
    window.copyActivityShareLink = copyActivityShareLink;
    window.sendChallengeToFriend = sendChallengeToFriend;
});