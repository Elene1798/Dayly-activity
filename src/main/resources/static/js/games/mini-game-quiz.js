
(function () {
    'use strict';

    const TIME_LIMIT_MS = 30000;

    function initQuizGame(root) {
        if (!root || root.dataset.quizInitialized === 'true') return;
        root.dataset.quizInitialized = 'true';

        const rawStr = root.dataset.questionsJson;
        const miniGameId = root.dataset.gameId;

        let raw = [];

        try {
            raw = rawStr ? JSON.parse(rawStr) : [];
        } catch (e) {
            console.error('Ошибка чтения вопросов викторины:', e);
        }

        if (!Array.isArray(raw) || raw.length === 0) {
            console.error('Вопросов для викторины нет!');
            return;
        }

        const questions = raw.map(q => ({
            id: q.id,
            topic: q.topic,
            text: q.questionText,
            correct: q.correctAnswer,
            wrong: [q.wrong1, q.wrong2, q.wrong3]
                .filter(v => typeof v === 'string' && v.trim() !== ''),
            image: q.imageFile
                ? '/files/quiz/' + q.imageFile
                : q.imageUrl,
            explanation: q.explanation
        }));

        const state = {
            queue: [],
            index: 0,
            score: 0,
            timerId: null,
            transitionTimeout: null,
            runId: 0,
            deadline: 0,
            answered: false,
            lastTopic: null,
            selectedTopic: null,
            selectedCount: 10,
            attemptToken: null,
            savingFailed: false,
            starting: false,
            screens: {
                topics: root.querySelector('[data-screen="topics"]'),
                count: root.querySelector('[data-screen="count"]'),
                question: root.querySelector('[data-screen="question"]'),
                result: root.querySelector('[data-screen="result"]')
            }
        };

        const el = {
            topicButtons: root.querySelectorAll('.quiz-topic-btn'),
            countButtons: root.querySelectorAll('.quiz-count-btn'),
            countNote: root.querySelector('[data-role="count-note"]'),
            startBtn: root.querySelector('[data-action="start-quiz"]'),
            restartBtn: root.querySelector('[data-action="restart"]'),
            progress: root.querySelector('[data-role="progress"]'),
            timer: root.querySelector('[data-role="timer"]'),
            timerFill: root.querySelector('[data-role="timer-fill"]'),
            image: root.querySelector('[data-role="image"]'),
            questionText: root.querySelector('[data-role="question-text"]'),
            answerButtons: root.querySelectorAll('[data-role="answer"]'),
            explanation: root.querySelector('[data-role="explanation"]'),
            score: root.querySelector('[data-role="score"]'),
            total: root.querySelector('[data-role="total"]'),
            resultEmoji: root.querySelector('[data-role="result-emoji"]'),
            resultTitle: root.querySelector('[data-role="result-title"]'),
            resultText: root.querySelector('[data-role="result-text"]')
        };

        function getCsrf() {
            const input = document.querySelector('input[name="_csrf"]');

            if (input) {
                return {
                    name: input.name,
                    value: input.value
                };
            }

            const metaToken = document.querySelector('meta[name="_csrf"]');
            const metaHeader = document.querySelector('meta[name="_csrf_header"]');

            if (metaToken && metaHeader) {
                return {
                    header: metaHeader.content,
                    value: metaToken.content
                };
            }

            return null;
        }

        async function post(url, values) {
            const formData = new FormData();

            Object.entries(values).forEach(([key, value]) => {
                if (Array.isArray(value)) {
                    value.forEach(item => formData.append(key, item));
                } else {
                    formData.append(key, value == null ? '' : value);
                }
            });

            const csrf = getCsrf();
            const headers = {};

            if (csrf) {
                if (csrf.name) {
                    formData.append(csrf.name, csrf.value);
                } else if (csrf.header) {
                    headers[csrf.header] = csrf.value;
                }
            }

            const response = await fetch(url, {
                method: 'POST',
                body: formData,
                headers: headers
            });

            if (!response.ok) {
                throw new Error('Ошибка сервера: ' + response.status);
            }

            return (await response.text()).trim();
        }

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
            if (topic === 'MIXED') {
                return questions.slice();
            }

            return questions.filter(q =>
                q.topic &&
                q.topic.toUpperCase().trim() === topic.toUpperCase().trim()
            );
        }

        function chooseTopic(topic) {
            const pool = poolByTopic(topic);
            if (pool.length === 0) {
                alert('Для этой темы пока нет вопросов!');
                return;
            }

            state.selectedTopic = topic;
            state.selectedCount = 10;
            updateCountOptions(pool.length);
            showScreen('count');
        }

        function updateCountOptions(availableCount) {
            el.countButtons.forEach(btn => {
                const count = Number(btn.dataset.questionCount);
                const unavailable = count > availableCount;
                btn.disabled = unavailable;
                btn.classList.toggle('is-selected', count === state.selectedCount && !unavailable);
            });

            if (state.selectedCount > availableCount) {
                state.selectedCount = [20, 15, 10, 5].find(count => count <= availableCount) || availableCount;
            }

            el.countButtons.forEach(btn => {
                btn.classList.toggle('is-selected', Number(btn.dataset.questionCount) === state.selectedCount);
            });

            if (availableCount < 5) {
                el.countNote.textContent = 'В этой теме пока недостаточно вопросов. Попробуйте тему «Ассорти».';
                el.startBtn.disabled = true;
            } else {
                el.countNote.textContent = 'Выбрано ' + state.selectedCount + ' ' + questionWord(state.selectedCount) + ' · доступно: ' + availableCount;
                el.startBtn.disabled = false;
            }
        }

        function questionWord(count) {
            const mod10 = count % 10;
            const mod100 = count % 100;
            if (mod10 === 1 && mod100 !== 11) return 'вопрос';
            if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return 'вопроса';
            return 'вопросов';
        }

        async function startTopic(topic, requestedCount) {
            if (state.starting) return;

            // Отменяем все действия предыдущей игры.
            state.runId++;

            if (state.transitionTimeout) {
                clearTimeout(state.transitionTimeout);
                state.transitionTimeout = null;
            }

            stopTimer();

            const pool = poolByTopic(topic);

            if (pool.length === 0) {
                alert('Для этой темы пока нет вопросов!');
                return;
            }

            state.starting = true;

            try {
                const selectedQuestions = shuffle(pool).slice(0, Math.min(requestedCount || state.selectedCount, pool.length));

                const token = await post('/mini-game/quiz/start', {
                    miniGameId: miniGameId,
                    topic: topic,
                    questionIds: selectedQuestions.map(q => q.id)
                });

                if (!token || token === 'ERROR') {
                    alert('Не удалось начать викторину. Попробуй ещё раз.');
                    return;
                }


                state.attemptToken = token === 'AUTH_REQUIRED' ? null : token;
                state.lastTopic = topic;
                state.queue = selectedQuestions;
                state.index = 0;
                state.score = 0;
                state.savingFailed = false;

                showScreen('question');
                renderQuestion();

            } catch (error) {
                console.error('Ошибка запуска викторины:', error);
                alert('Не удалось связаться с сервером. Попробуй ещё раз.');
            } finally {
                state.starting = false;
            }
        }

        function renderQuestion() {
            stopTimer();
            state.answered = false;

            const q = state.queue[state.index];

            if (!q) {
                renderResult();
                return;
            }

            el.progress.textContent =
                'Вопрос ' + (state.index + 1) + ' / ' + state.queue.length;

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
            el.timerFill.style.width =
                (left / TIME_LIMIT_MS * 100) + '%';

            if (sec <= 10 && sec > 0) {
                el.timerFill.classList.add('is-warning');
                el.timer.classList.add('is-warning');
            } else {
                el.timerFill.classList.remove('is-warning');
                el.timer.classList.remove('is-warning');
            }

            if (left <= 0) {
                stopTimer();
                handleTimeout();
            }
        }

        function lockAnswers() {
            el.answerButtons.forEach(btn => {
                btn.disabled = true;
            });
        }

        function revealCorrect(q) {
            el.answerButtons.forEach(btn => {
                if (btn.textContent.trim() === q.correct.trim()) {
                    btn.classList.add('is-correct');
                }
            });

            if (q.explanation) {
                el.explanation.textContent = q.explanation;
                el.explanation.hidden = false;
            }
        }

        async function saveAnswer(q, selectedAnswer) {

            if (!state.attemptToken) {
                return Promise.resolve('GUEST');
            }

            try {
                const result = await post('/mini-game/quiz/answer', {
                    attemptToken: state.attemptToken,
                    questionId: q.id,
                    selectedAnswer: selectedAnswer
                });

                if (result === 'ERROR' || result === 'AUTH_REQUIRED') {
                    state.savingFailed = true;
                    console.error('Ответ не сохранён:', result);
                }

                return result;

            } catch (error) {
                state.savingFailed = true;
                console.error('Ошибка сохранения ответа:', error);
                return 'ERROR';
            }
        }

        function scheduleNextQuestion(runId) {
            state.transitionTimeout = setTimeout(() => {
                // Если пользователь уже вышел к темам
                // или начал новую игру — ничего не делаем.
                if (runId !== state.runId) return;

                if (state.screens.question.hidden) return;

                state.transitionTimeout = null;
                nextQuestion();
            }, 3000);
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
                revealCorrect(q);
            }

            const currentRunId = state.runId;

            saveAnswer(q, selectedAnswer).finally(() => {
                scheduleNextQuestion(currentRunId);
            });
        }

        function handleTimeout() {
            if (state.answered) return;

            state.answered = true;
            lockAnswers();

            const q = state.queue[state.index];

            revealCorrect(q);

            const currentRunId = state.runId;

            saveAnswer(q, '').finally(() => {
                scheduleNextQuestion(currentRunId);
            });
        }

        function nextQuestion() {
            state.index++;

            if (state.index >= state.queue.length) {
                renderResult();
            } else {
                renderQuestion();
            }
        }

        async function renderResult() {
            stopTimer();
            showScreen('result');

            const maxScore = state.queue.length;
            const score = state.score;
            const percent = maxScore > 0
                ? (score / maxScore) * 100
                : 0;

            el.score.textContent = score;
            el.total.textContent = maxScore;

            if (percent === 100) {
                el.resultEmoji.textContent = '🏆';
                el.resultTitle.textContent = 'Идеально!';
                el.resultText.textContent =
                    'Ты настоящий гений! Все ответы верны!';
                triggerConfetti();

            } else if (percent >= 80) {
                el.resultEmoji.textContent = '🌟';
                el.resultTitle.textContent = 'Отлично!';
                el.resultText.textContent =
                    'Превосходный результат! Так держать!';
                triggerConfetti();

            } else if (percent >= 50) {
                el.resultEmoji.textContent = '👍';
                el.resultTitle.textContent = 'Хорошо!';
                el.resultText.textContent =
                    'Неплохой результат, но можно лучше!';

            } else {
                el.resultEmoji.textContent = '🤔';
                el.resultTitle.textContent = 'Есть над чем поработать';
                el.resultText.textContent =
                    'Попробуй еще раз, у тебя обязательно получится!';
            }

            if (state.attemptToken) {
                try {
                    const result = await post('/mini-game/quiz/finish', {
                        attemptToken: state.attemptToken
                    });

                    if (result === 'INCOMPLETE' || result === 'ERROR') {
                        state.savingFailed = true;
                    }

                    if (state.savingFailed) {
                        el.resultText.textContent +=
                            ' Не удалось сохранить результат викторины.';
                    }

                } catch (error) {
                    state.savingFailed = true;
                    console.error('Ошибка завершения викторины:', error);

                    el.resultText.textContent +=
                        ' Не удалось сохранить результат викторины.';
                }

                state.attemptToken = null;
            }
        }

        function triggerConfetti() {
            const colors = [
                '#4caf50',
                '#2196f3',
                '#ff9800',
                '#e91e63',
                '#ffeb3b'
            ];

            for (let i = 0; i < 100; i++) {
                const confetti = document.createElement('div');
                confetti.classList.add('confetti');

                confetti.style.backgroundColor =
                    colors[Math.floor(Math.random() * colors.length)];

                confetti.style.left = Math.random() * 100 + 'vw';
                confetti.style.animationDelay =
                    (Math.random() * 1.5) + 's';

                confetti.style.animationDuration =
                    (Math.random() * 2 + 2) + 's';

                const size = Math.random() * 8 + 5;

                confetti.style.width = size + 'px';
                confetti.style.height = size + 'px';

                if (Math.random() > 0.5) {
                    confetti.style.borderRadius = '50%';
                }

                document.body.appendChild(confetti);

                setTimeout(() => confetti.remove(), 4000);
            }
        }

        function backToTopics() {
            // Останавливаем текущую игру.
            state.runId++;

            stopTimer();

            if (state.transitionTimeout) {
                clearTimeout(state.transitionTimeout);
                state.transitionTimeout = null;
            }

            // Сбрасываем данные текущего раунда.
            state.attemptToken = null;
            state.queue = [];
            state.index = 0;
            state.score = 0;
            state.answered = true;
            state.savingFailed = false;

            // Возвращаемся к выбору темы.
            showScreen('topics');
        }

        el.topicButtons.forEach(btn => {
            btn.addEventListener('click', () => chooseTopic(btn.dataset.topic));
        });

        el.countButtons.forEach(btn => {
            btn.addEventListener('click', () => {
                if (btn.disabled) return;
                state.selectedCount = Number(btn.dataset.questionCount);
                el.countButtons.forEach(option => {
                    option.classList.toggle('is-selected', option === btn);
                });
                const available = poolByTopic(state.selectedTopic).length;
                el.countNote.textContent = 'Выбрано ' + state.selectedCount + ' ' + questionWord(state.selectedCount) + ' · доступно: ' + available;
            });
        });

        if (el.startBtn) {
            el.startBtn.addEventListener('click', () => {
                if (state.selectedTopic) startTopic(state.selectedTopic, state.selectedCount);
            });
        }

        const backToTopicsFromCount = root.querySelector('[data-action="back-to-topics"]');
        if (backToTopicsFromCount) backToTopicsFromCount.addEventListener('click', () => showScreen('topics'));

        root.querySelectorAll('[data-action="to-topics"]').forEach(btn => {
            btn.addEventListener('click', backToTopics);
        });

        if (el.restartBtn) {
            el.restartBtn.addEventListener('click', () => {
                if (state.lastTopic) {
                    startTopic(state.lastTopic, state.selectedCount);
                }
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
