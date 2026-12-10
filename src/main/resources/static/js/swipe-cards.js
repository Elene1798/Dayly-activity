document.addEventListener('DOMContentLoaded', () => {
    const container = document.getElementById('swipe-container');
    const cards = Array.from(document.querySelectorAll('.swipe-card'));

    // Блоки для управления
    const emptyState = document.getElementById('empty-state');
    const navBackBtn = document.getElementById('nav-back-btn'); // <--- ПЕРЕНЕСЛИ СЮДА

    let currentIndex = 0;
    let startX = 0;
    let currentX = 0;
    let isDragging = false;
    let isClick = false;
    let activeCard = null;

    // 1. Раскладка карточек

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

            // Текущая карточка
            if (offset === 0) {
                card.style.display = 'block';
                card.style.zIndex = 100;
                card.style.transform = 'scale(1) translateY(0)';
                card.style.opacity = '1';
                card.style.pointerEvents = 'auto';

                activeCard = card;
            }

            // Показываем только две следующие карточки
            else if (offset > 0 && offset <= 2) {
                card.style.display = 'block';
                card.style.zIndex = 100 - offset;
                card.style.transform =
                    `scale(${1 - offset * 0.05}) translateY(${offset * 15}px)`;
                card.style.opacity = 1 - offset * 0.15;

                // Без blur — уменьшаем нагрузку на iPhone
                card.style.filter = 'none';
            }
        });
    }

    // 2. Свайпы
    function startDrag(e) {
        if (!activeCard) return;
        if (e.target.closest('button') || e.target.closest('form') || e.target.closest('a') || e.target.closest('input')) {
            return;
        }

        isDragging = true;
        isClick = true;
        startX = e.type === 'touchstart' ? e.touches[0].clientX : e.clientX;
        activeCard.style.transition = 'none';
    }

    function drag(e) {
        if (!isDragging || !activeCard) return;
        const clientX = e.type === 'touchmove' ? e.touches[0].clientX : e.clientX;
        currentX = clientX - startX;

        if (Math.abs(currentX) > 5) isClick = false;
        activeCard.style.transform = `translateX(${currentX}px) rotate(${currentX * 0.05}deg)`;
    }

    function endDrag() {
        if (!isDragging || !activeCard) return;
        isDragging = false;
        activeCard.style.transition = 'transform 0.3s ease, opacity 0.3s ease';

        if (isClick) {
            activeCard.style.transform = '';
            currentX = 0;
            return;
        }

        if (currentX > 100) {
            // Вправо (следующая)
            activeCard.classList.add('swiped-right');
            setTimeout(() => {
                activeCard.style.pointerEvents = 'none';
                currentIndex++;
                if (currentIndex < cards.length) {
                    applyStackStyles();
                } else {
                    // Карточки закончились
                    container.style.display = 'none';
                    if (emptyState) emptyState.style.display = 'block';
                    if (navBackBtn) navBackBtn.style.display = 'none'; // Теперь ошибки не будет
                }
            }, 300);
        } else if (currentX < -100 && currentIndex > 0) {
            // Влево (назад)
            activeCard.classList.add('swiped-left');
            setTimeout(() => {
                currentIndex--;
                activeCard.classList.remove('swiped-left');
                activeCard.style.transform = '';
                activeCard.style.filter = 'none';
                applyStackStyles();
            }, 300);
        } else {
            // Возврат
            activeCard.style.transform = '';
            applyStackStyles();
        }
        currentX = 0;
    }

    // Инициализация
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

    // Вешаем глобальные события
    document.addEventListener('mousedown', startDrag);
    document.addEventListener('touchstart', startDrag, { passive: true });
    document.addEventListener('mousemove', drag);
    document.addEventListener('touchmove', drag, { passive: true });
    document.addEventListener('mouseup', endDrag);
    document.addEventListener('touchend', endDrag);

    // 3. AJAX для кнопок (без изменений)
    document.querySelectorAll('.ajax-action-form').forEach(form => {
        form.addEventListener('mousedown', (e) => e.stopPropagation());
        form.addEventListener('touchstart', (e) => e.stopPropagation(), { passive: true });

        form.addEventListener('submit', function(e) {
            e.preventDefault();
            e.stopPropagation();

            const formData = new FormData(form);
            const btn = form.querySelector('.action-btn');
            if (!btn) return;

            btn.disabled = true;

            fetch(form.action, {
                method: 'POST',
                body: formData,
                headers: { 'X-Requested-With': 'XMLHttpRequest' }
            })
                .then(response => response.text())
                .then(text => {
                    const span = btn.querySelector('span');

                    if (text === 'LIKED') {
                        if (span) { span.textContent = '❤️'; btn.classList.add('active'); }
                    } else if (text === 'UNLIKED') {
                        if (span) { span.textContent = '♡'; btn.classList.remove('active'); }
                    }

                    if (text === 'FAVORITED') {
                        if (span) { span.textContent = '⭐'; btn.classList.add('active'); }
                    } else if (text === 'UNFAVORITED') {
                        if (span) { span.textContent = '☆'; btn.classList.remove('active'); }
                    }

                    if (btn.classList.contains('completion-button')) {
                        if (text === 'COMPLETED') {
                            btn.classList.add('completed');
                        } else if (text === 'UNCOMPLETED') {
                            btn.classList.remove('completed');
                        }
                    }
                })
                .catch(err => console.error('Ошибка:', err))
                .finally(() => btn.disabled = false);
        });
    });

    // Безопасное снятие фокуса
    if (document.activeElement && document.activeElement !== document.body) {
        document.activeElement.blur();
    }

    // Обработка кнопок для гостя (делегирование событий)
    document.addEventListener('click', function(e) {
        const authBtn = e.target.closest('.auth-btn');
        if (!authBtn) return;

        e.preventDefault();
        e.stopPropagation();

        const card = authBtn.closest('.swipe-card');
        if (!card) return;
        const message = card.querySelector('.auth-message');
        if (!message) return;

        message.classList.add('show');
        setTimeout(function () {
            message.classList.remove('show');
        }, 4000);
    });

});