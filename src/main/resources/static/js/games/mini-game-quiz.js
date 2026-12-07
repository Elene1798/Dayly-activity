(function () {
    'use strict';

    const QUESTION_COUNT = 5;
    const TIME_LIMIT_MS = 30000;

    function initQuizGame(root) {
        if (!root || root.dataset.quizInitialized === 'true') return;
        root.dataset.quizInitialized = 'true';

        console.log('=== QUIZ INIT STARTED ===');
        console.log('Topic buttons:', root.querySelectorAll('.quiz-topic-btn').length);

        // Читаем строку JSON из data-атрибута
        const rawStr = root.dataset.questionsJson;
        let raw = [];

        if (rawStr) {
            try {
                raw = JSON.parse(rawStr);
                console.log('Raw data loaded successfully:', raw);
            } catch (e) {
                console.error('Ошибка парсинга JSON из data-атрибута:', e);
                console.log('Строка, которую пытались распарсить:', rawStr);
            }
        } else {
            console.warn('Атрибут data-questions-json пуст или не найден!');
        }

        if (!Array.isArray(raw) || raw.length === 0) {
            console.error('Вопросов нет!');
            return;
        }

        // 2. Маппинг данных с защитой от null/undefined
        const questions = raw.map(q => ({
            id: q.id,
            topic: q.topic,
            text: q.questionText,
            correct: q.correctAnswer,
            // Безопасный фильтр: берем только непустые строки
            wrong: [q.wrong1, q.wrong2, q.wrong3].filter(v => typeof v === 'string' && v.trim() !== ''),
            image: q.imageFile ? ('/files/quiz/' + q.imageFile) : q.imageUrl,
            explanation: q.explanation
        }));

        const state = {
            queue: [],
            index: 0,
            score: 0,
            timerId: null,
            deadline: 0,
            answered: false,
            lastTopic: null,
            screens: {
                topics: root.querySelector('[data-screen="topics"]'),
                question: root.querySelector('[data-screen="question"]'),
                result: root.querySelector('[data-screen="result"]')
            }
        };

        const el = {
            topicButtons: root.querySelectorAll('.quiz-topic-btn'),
            restartBtn: root.querySelector('[data-action="restart"]'),
            progress: root.querySelector('[data-role="progress"]'),
            timer: root.querySelector('[data-role="timer"]'),
            timerFill: root.querySelector('[data-role="timer-fill"]'),
            image: root.querySelector('[data-role="image"]'),
            questionText: root.querySelector('[data-role="question-text"]'),
            answerButtons: root.querySelectorAll('[data-role="answer"]'),
            explanation: root.querySelector('[data-role="explanation"]'),
            result: root.querySelector('[data-role="result"]'),
            resultEmoji: root.querySelector('[data-role="result-emoji"]'),
            resultTitle: root.querySelector('[data-role="result-title"]'),
            score: root.querySelector('[data-role="score"]'),
            total: root.querySelector('[data-role="total"]'),
            resultText: root.querySelector('[data-role="result-text"]')
        };

        function shuffle(arr) {
            const a = arr.slice();
            for (let i = a.length - 1; i > 0; i--) {
                const j = Math.floor(Math.random() * (i + 1));
                [a[i], a[j]] = [a[j], a[i]];
            }
            return a;
        }

        function showScreen(name) {
            Object.entries(state.screens).forEach(([key, node]) => {
                if (!node) return;
                node.hidden = key !== name;
            });
        }

        function poolByTopic(topic) {
            if (topic === 'MIXED') return questions.slice();

            // Приводим к одному регистру и убираем пробелы
            return questions.filter(q =>
                q.topic && q.topic.toUpperCase().trim() === topic.toUpperCase().trim()
            );
        }

        function startTopic(topic) {
            console.log('Клик по теме:', topic);
            console.log('Доступные темы в базе:', questions.map(q => q.topic));

            const pool = poolByTopic(topic);
            console.log('Найдено вопросов в пуле:', pool.length);

            if (pool.length === 0) {
                alert('Для этой темы пока нет вопросов!');
                return;
            }

            state.lastTopic = topic;
            state.queue = shuffle(pool).slice(0, QUESTION_COUNT);
            state.index = 0;
            state.score = 0;
            showScreen('question');
            renderQuestion();
        }

        function renderQuestion() {
            stopTimer();
            state.answered = false;

            const q = state.queue[state.index];
            if (!q) return renderResult();

            el.progress.textContent = (state.index + 1) + ' / ' + state.queue.length;
            el.questionText.textContent = q.text;

            if (q.image) {
                el.image.src = q.image;
                el.image.hidden = false;
            } else {
                el.image.hidden = true;
                el.image.removeAttribute('src');
            }

            const options = shuffle([q.correct, ...q.wrong]);

            el.answerButtons.forEach((btn, i) => {
                const value = options[i];
                btn.hidden = value == null;
                btn.textContent = value || '';
                btn.dataset.correct = (value === q.correct) ? 'true' : 'false';
                btn.classList.remove('is-correct', 'is-wrong');
                btn.disabled = false;
                btn.onclick = () => handleAnswer(btn, q);
            });

            el.explanation.hidden = true;
            el.explanation.textContent = '';

            startTimer();
        }

        function startTimer() {
            state.deadline = Date.now() + TIME_LIMIT_MS;
            updateTimerUi();
            state.timerId = setInterval(updateTimerUi, 100);
        }

        function stopTimer() {
            if (state.timerId) {
                clearInterval(state.timerId);
                state.timerId = null;
            }
        }

        function updateTimerUi() {
            const left = Math.max(0, state.deadline - Date.now());
            const sec = Math.ceil(left / 1000);
            el.timer.textContent = sec;
            el.timerFill.style.width = (left / TIME_LIMIT_MS * 100) + '%';

            // Меняем цвет на красный, если осталось 10 секунд или меньше
            if (sec <= 10 && sec > 0) {
                el.timerFill.style.backgroundColor = '#e74c3c';
                el.timer.style.color = '#e74c3c';
            } else {
                el.timerFill.style.backgroundColor = '#4caf50';
                el.timer.style.color = '#2c3e50';
            }

            if (left <= 0) {
                stopTimer();
                handleTimeout();
            }
        }

        function lockAnswers() {
            el.answerButtons.forEach(b => {
                b.disabled = true;
            });
        }

        function revealCorrect(q) {
            el.answerButtons.forEach(b => {
                // Сравниваем текст кнопки с правильным ответом
                if (b.textContent.trim() === q.correct.trim()) {
                    b.classList.add('is-correct');
                }
            });
            if (q.explanation) {
                el.explanation.textContent = q.explanation;
                el.explanation.hidden = false;
            }
        }

        function handleAnswer(btn, q) {
            if (state.answered) return;
            state.answered = true;
            stopTimer();
            lockAnswers();

            const selectedAnswer = btn.textContent.trim();
            const isCorrect = selectedAnswer === q.correct.trim();

            if (isCorrect) {
                btn.classList.add('is-correct');
                state.score++;
            } else {
                btn.classList.add('is-wrong');
                revealCorrect(q); // Подсветит правильный ответ зеленым
            }

            // Сохранение правильного ответа
            if (isCorrect) {
                const csrfInput = document.querySelector('input[name="_csrf"]');
                const formData = new FormData();
                formData.append("questionId", q.id);
                if (csrfInput) formData.append(csrfInput.name, csrfInput.value);

                fetch('/mini-game/quiz/save-correct-answer', {
                    method: 'POST',
                    body: formData
                }).catch(err => console.error(err));
            }

            setTimeout(nextQuestion, 1500);
        }

        function handleTimeout() {
            if (state.answered) return;
            state.answered = true;
            lockAnswers();
            revealCorrect(state.queue[state.index]);
            setTimeout(nextQuestion, 1500);
        }

        function nextQuestion() {
            state.index++;
            if (state.index >= state.queue.length) {
                renderResult();
            } else {
                renderQuestion();
            }
        }

        function renderResult() {
            stopTimer();
            showScreen('result');

            const maxScore = state.queue.length;
            const score = state.score;
            const percent = (score / maxScore) * 100;

            el.score.textContent = score;
            el.total.textContent = maxScore;

            // Определяем текст и эмодзи в зависимости от результата
            if (percent === 100) {
                el.resultEmoji.textContent = '🏆';
                el.resultTitle.textContent = 'Идеально!';
                el.resultText.textContent = 'Ты настоящий гений! Все ответы верны!';
                triggerConfetti(); // Запускаем конфетти
            } else if (percent >= 80) {
                el.resultEmoji.textContent = '🌟';
                el.resultTitle.textContent = 'Отлично!';
                el.resultText.textContent = 'Превосходный результат! Так держать!';
                triggerConfetti();
            } else if (percent >= 50) {
                el.resultEmoji.textContent = '👍';
                el.resultTitle.textContent = 'Хорошо!';
                el.resultText.textContent = 'Неплохой результат, но можно лучше!';
            } else {
                el.resultEmoji.textContent = '🤔';
                el.resultTitle.textContent = 'Есть над чем поработать';
                el.resultText.textContent = 'Попробуй еще раз, у тебя обязательно получится!';
            }
        }

        // Простая функция конфетти
        function triggerConfetti() {
            const colors = ['#4caf50', '#2196f3', '#ff9800', '#e91e63', '#ffeb3b'];

            for (let i = 0; i < 100; i++) { // Увеличили до 100 штук для красоты
                const confetti = document.createElement('div');
                confetti.classList.add('confetti');

                // Случайный цвет
                confetti.style.backgroundColor = colors[Math.floor(Math.random() * colors.length)];

                // Случайная позиция по X (от 0 до 100% ширины экрана)
                confetti.style.left = Math.random() * 100 + 'vw';

                // Случайная задержка (чтобы падали не все сразу)
                confetti.style.animationDelay = (Math.random() * 1.5) + 's';

                // Случайная длительность (от 2 до 4 секунд)
                confetti.style.animationDuration = (Math.random() * 2 + 2) + 's';

                // Случайный размер
                const size = Math.random() * 8 + 5;
                confetti.style.width = size + 'px';
                confetti.style.height = size + 'px';

                // Случайная форма (круг или квадрат)
                if (Math.random() > 0.5) {
                    confetti.style.borderRadius = '50%';
                }

                document.body.appendChild(confetti);

                // Удаляем элемент, когда он упадет
                setTimeout(() => {
                    confetti.remove();
                }, 4000);
            }
        }

        function backToTopics() {
            stopTimer();
            state.answered = true;
            showScreen('topics');
        }

        // Привязка обработчиков
        el.topicButtons.forEach(btn => {
            btn.addEventListener('click', () => startTopic(btn.dataset.topic));
        });

        root.querySelectorAll('[data-action="to-topics"]').forEach(b => {
            b.addEventListener('click', backToTopics);
        });

        if (el.restartBtn) {
            el.restartBtn.addEventListener('click', () => {
                if (state.lastTopic) startTopic(state.lastTopic);
            });
        }

        showScreen('topics');
    }

    window.initializeQuizGame = initQuizGame;
    window.initQuizGame = initQuizGame;

    document.addEventListener('DOMContentLoaded', () => {
        document.querySelectorAll('[data-quiz-game]').forEach(initQuizGame);
    });
})();