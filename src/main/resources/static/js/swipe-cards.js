document.addEventListener('DOMContentLoaded', () => {
    const container = document.getElementById('swipe-container');
    const cards = Array.from(document.querySelectorAll('.swipe-card'));
    const endMessage = document.getElementById('end-message');

    let currentIndex = 0;
    let startX = 0;
    let currentX = 0;
    let isDragging = false;
    let isClick = false;

    // 1. Раскладка карточек
    function applyStackStyles() {
        cards.forEach((card, index) => {
            const offset = index - currentIndex;

            // Полностью сбрасываем все стили перед применением новых
            card.style.display = 'none';
            card.style.filter = 'none';
            card.style.pointerEvents = 'none';

            // ВАЖНО: Сбрасываем классы, которые могли остаться от предыдущих свайпов
            card.classList.remove('swiped-left', 'swiped-right');

            if (offset === 0) {
                // АКТИВНАЯ КАРТОЧКА
                card.style.display = 'block';
                card.style.zIndex = 100;
                card.style.transform = 'scale(1) translateY(0)';
                card.style.opacity = '1';
                card.style.filter = 'none';
                card.style.pointerEvents = 'auto';
            } else if (offset > 0) {
                // КАРТОЧКИ В СТОПКЕ ПОЗАДИ
                card.style.display = 'block';
                card.style.zIndex = 100 - offset;
                card.style.transform = `scale(${1 - offset * 0.05}) translateY(${offset * 15}px)`;
                card.style.opacity = 1 - offset * 0.15;
                // Блюр только для тех, кто позади
                card.style.filter = `blur(${offset * 3}px)`;
            }
        });
    }

    // 2. Свайпы
    function attachSwipeEvents(card) {
        if (!card) return;

        card.addEventListener('mousedown', startDrag);
        card.addEventListener('touchstart', startDrag, { passive: true });

        function startDrag(e) {
            // Если кликнули по кнопке или ссылке, не запускаем свайп
            if (e.target.closest('button') || e.target.closest('form') || e.target.closest('a')) {
                return;
            }

            isDragging = true;
            isClick = true;
            startX = e.type === 'touchstart' ? e.touches[0].clientX : e.clientX;
            card.style.transition = 'none';
        }

        window.addEventListener('mousemove', drag);
        window.addEventListener('touchmove', drag, { passive: true });

        function drag(e) {
            if (!isDragging) return;
            const clientX = e.type === 'touchmove' ? e.touches[0].clientX : e.clientX;
            currentX = clientX - startX;

            if (Math.abs(currentX) > 5) isClick = false;

            card.style.transform = `translateX(${currentX}px) rotate(${currentX * 0.05}deg)`;
        }

        window.addEventListener('mouseup', endDrag);
        window.addEventListener('touchend', endDrag);

        function endDrag() {
            if (!isDragging) return;
            isDragging = false;
            card.style.transition = 'transform 0.3s ease, opacity 0.3s ease';

            if (isClick) {
                card.style.transform = '';
                currentX = 0;
                return;
            }

            if (currentX > 100) {
                // Вправо
                card.classList.add('swiped-right');
                setTimeout(() => {
                    card.style.pointerEvents = 'none';
                    currentIndex++;
                    if (currentIndex < cards.length) {
                        attachSwipeEvents(cards[currentIndex]);
                        applyStackStyles();
                    } else {
                        container.style.display = 'none';
                        endMessage.style.display = 'block';
                    }
                }, 300);
            } else if (currentX < -100 && currentIndex > 0) {
                // Влево (назад)
                card.classList.add('swiped-left');

                setTimeout(() => {
                    currentIndex--; // Уменьшаем индекс

                    // Сбрасываем класс, который улетел
                    card.classList.remove('swiped-left');
                    card.style.transform = ''; // Убираем трансформацию
                    card.style.filter = 'none'; // Жестко убираем фильтр

                    applyStackStyles(); // Пересчитываем стопку заново
                    attachSwipeEvents(cards[currentIndex]);
                }, 300);
            } else {
                // Возврат
                card.style.transform = '';
                applyStackStyles();
            }
            currentX = 0;
        }
    }

    if (cards.length > 0) {
        applyStackStyles();
        attachSwipeEvents(cards[0]);
    } else {
        endMessage.style.display = 'block';
    }

    // 3. AJAX для кнопок
    document.querySelectorAll('.ajax-action-form').forEach(form => {
        // Блокируем клики по самой форме, чтобы свайп не перехватывал их
        form.addEventListener('mousedown', (e) => e.stopPropagation());
        form.addEventListener('touchstart', (e) => e.stopPropagation(), { passive: true });

        form.addEventListener('submit', function(e) {
            e.preventDefault();
            e.stopPropagation(); // Останавливаем всплытие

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
                    if (span) {
                        if (span.textContent === '♡') { span.textContent = '❤️'; btn.classList.add('active'); }
                        else if (span.textContent === '❤️') { span.textContent = '♡'; btn.classList.remove('active'); }
                        if (span.textContent === '☆') { span.textContent = '⭐'; btn.classList.add('active'); }
                        else if (span.textContent === '⭐') { span.textContent = '☆'; btn.classList.remove('active'); }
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
});

// 4. Глобальная функция для показа сообщения гостю
window.showAuthMessage = function(buttonElement) {
    const card = buttonElement.closest('.swipe-card');
    if (!card) return;

    const message = card.querySelector('.auth-message');
    if (!message) return;

    message.classList.add('show');

    setTimeout(function () {
        message.classList.remove('show');
    }, 4000);
};