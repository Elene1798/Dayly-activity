function initializeDrawGame(game, options = {}) {
    if (!game || game.dataset.drawInitialized === 'true') return;
    game.dataset.drawInitialized = 'true';

    const lobby = game.querySelector('[data-draw-lobby]');
    const play = game.querySelector('[data-draw-play]');
    const status = game.querySelector('[data-draw-status]');
    const playStatus = game.querySelector('[data-draw-play-status]');
    const roleEl = game.querySelector('[data-draw-role]');
    const roomCodeEl = game.querySelector('[data-draw-room-code]');
    const timerEl = game.querySelector('[data-draw-timer]');
    const wordBanner = game.querySelector('[data-draw-word]');
    const wordText = game.querySelector('[data-draw-word-text]');
    const canvas = game.querySelector('[data-draw-canvas]');

    const painterControls = game.querySelector('[data-draw-painter-controls]');
    const guessControls = game.querySelector('[data-draw-guess-controls]');
    const guessInput = game.querySelector('[data-draw-chat-input]');

    const chat = game.querySelector('[data-draw-chat]');
    const chatMessages = game.querySelector('[data-draw-chat-messages]');
    const chatEmpty = game.querySelector('[data-draw-chat-empty]');
    const chatForm = game.querySelector('[data-draw-chat-form]');
    const chatSendButton = game.querySelector('[data-draw-chat-send]');
    const chatGuessButton = game.querySelector('[data-draw-chat-guess]');
    const chatHint = game.querySelector('[data-draw-chat-hint]');
    const chatToggle = game.querySelector('[data-draw-chat-toggle]');
    const chatClose = game.querySelector('[data-draw-chat-close]');
    const chatUnread = game.querySelector('[data-draw-chat-unread]');
    const emojiToggle = game.querySelector('[data-draw-chat-emoji-toggle]');
    const emojiPanel = game.querySelector('[data-draw-chat-emoji-panel]');

    let chatUnreadCount = 0;

    const playersEl = game.querySelector('[data-draw-players]');
    const playerCountEl = game.querySelector('[data-draw-player-count]');

    const createButton = game.querySelector('[data-draw-create]');
    const joinButton = game.querySelector('[data-draw-join]');
    const codeInput = game.querySelector('[data-draw-code-input]');
    const clearButton = game.querySelector('[data-draw-clear]');
    const eraserButton = game.querySelector('[data-draw-eraser]');
    const pauseButton = game.querySelector('[data-draw-pause]');
    const pauseIcon = game.querySelector('[data-draw-pause-icon]');
    const skipButton = game.querySelector('[data-draw-skip]');
    const guessButton = game.querySelector('[data-draw-guess-submit]');
    const copyButton = game.querySelector('[data-draw-copy]');
    const nextButton = game.querySelector('[data-draw-next]');
    const exitButton = game.querySelector('[data-draw-exit]');
    const shareWrapper = game.querySelector('[data-draw-share-wrapper]');
    const shareToggle = game.querySelector('[data-draw-share-toggle]');
    const sharePopover = game.querySelector('[data-draw-share-popover]');
    const friendsListEl = game.querySelector('[data-draw-friends-list]');
    const shareFeedbackEl = game.querySelector('[data-draw-share-feedback]');

    if (!canvas || !lobby || !play || !status || !playStatus) {
        console.error(
            'Draw and Guess: не найдены обязательные элементы HTML.'
        );
        return;
    }

    const ctx = canvas.getContext('2d');

    if (!ctx) {
        console.error(
            'Draw and Guess: не удалось создать контекст canvas.'
        );
        return;
    }

    // Единое внутреннее разрешение холста.
    const CANVAS_W = 1000;
    const CANVAS_H = 600;

    canvas.width = CANVAS_W;
    canvas.height = CANVAS_H;
    canvas.style.touchAction = 'none';

    let stompClient = null;
    let roomId = null;
    let myRole = null;

    let drawing = false;
    let eraserEnabled = false;
    let gamePaused = false;

    let timerInterval = null;
    let timeLeft = 90;

    let roomSubscription = null;
    let connecting = false;
    let localLastPoint = null;
    let remoteLastPoint = null;
    let subscribedRoomId = null;
    let isRoomCreator = false;


    // --------------------------------------------------
    // CANVAS
    // --------------------------------------------------

    function clearCanvasLocal() {
        ctx.save();
        ctx.globalCompositeOperation = 'source-over';
        ctx.fillStyle = '#ffffff';
        ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
        ctx.restore();

        localLastPoint = null;
        remoteLastPoint = null;
        drawing = false;
    }

    clearCanvasLocal();

    function getCanvasPoint(e) {
        const rect = canvas.getBoundingClientRect();

        if (!rect.width || !rect.height) {
            return null;
        }

        return {
            x: Math.max(
                0,
                Math.min(1, (e.clientX - rect.left) / rect.width)
            ),
            y: Math.max(
                0,
                Math.min(1, (e.clientY - rect.top) / rect.height)
            )
        };
    }

    function drawSegment(from, to, useEraser = false) {
        ctx.save();

        ctx.globalCompositeOperation = useEraser
            ? 'destination-out'
            : 'source-over';

        ctx.strokeStyle = '#382273';
        ctx.lineWidth = useEraser ? 24 : 4;
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';

        ctx.beginPath();
        ctx.moveTo(from.x * CANVAS_W, from.y * CANVAS_H);
        ctx.lineTo(to.x * CANVAS_W, to.y * CANVAS_H);
        ctx.stroke();

        ctx.restore();
    }

    // Рисование художником на своём экране.
    function drawLocal(point, isStart) {
        if (!point) return;

        if (isStart || !localLastPoint) {
            localLastPoint = point;
            return;
        }

        drawSegment(localLastPoint, point, eraserEnabled);
        localLastPoint = point;
    }

    // Отображение штрихов, полученных от другого игрока.
    function drawRemote(data) {
        if (gamePaused) return;

        if (
            typeof data.x !== 'number' ||
            typeof data.y !== 'number' ||
            !Number.isFinite(data.x) ||
            !Number.isFinite(data.y)
        ) {
            return;
        }

        const point = {
            x: Math.max(0, Math.min(1, data.x)),
            y: Math.max(0, Math.min(1, data.y))
        };

        if (data.start === true || !remoteLastPoint) {
            remoteLastPoint = point;
            return;
        }

        drawSegment(
            remoteLastPoint,
            point,
            data.eraser === true
        );

        remoteLastPoint = point;
    }

    // --------------------------------------------------
    // TIMER
    // --------------------------------------------------

    function stopTimer() {
        if (timerInterval !== null) {
            clearInterval(timerInterval);
        }

        timerInterval = null;
    }

    function startTimer(seconds) {
        stopTimer();

        timeLeft = Math.max(0, Number(seconds) || 90);

        if (timerEl) {
            timerEl.textContent = Math.ceil(timeLeft);
        }

        if (gamePaused || timeLeft <= 0) {
            return;
        }

        let lastTick = Date.now();

        timerInterval = setInterval(function () {
            if (gamePaused) {
                stopTimer();
                return;
            }

            const now = Date.now();
            const elapsedSeconds = (now - lastTick) / 1000;

            lastTick = now;
            timeLeft = Math.max(0, timeLeft - elapsedSeconds);

            if (timerEl) {
                timerEl.textContent = Math.ceil(timeLeft);
            }

            if (timeLeft <= 0) {
                stopTimer();
                drawing = false;
                localLastPoint = null;
                remoteLastPoint = null;
            }
        }, 200);
    }

    // --------------------------------------------------
    // PAUSE BUTTON UI
    // --------------------------------------------------

    function updatePauseUI() {
        if (pauseButton) {
            pauseButton.disabled = !roomId || !myRole;

            pauseButton.setAttribute(
                'aria-pressed',
                String(gamePaused)
            );

            pauseButton.setAttribute(
                'aria-label',
                gamePaused
                    ? 'Продолжить игру'
                    : 'Поставить игру на паузу'
            );

            pauseButton.title = gamePaused
                ? 'Продолжить'
                : 'Пауза';
        }

        if (pauseIcon) {
            pauseIcon.textContent = gamePaused ? '▶' : 'Ⅱ';
        }
    }

    // --------------------------------------------------
    // CHAT
    // --------------------------------------------------

    function setChatOpen(open) {
        if (!chat) return;

        chat.classList.toggle('is-open', open);

        if (chatToggle) {
            chatToggle.setAttribute('aria-expanded', String(open));

            const icon = chatToggle.querySelector('.draw-chat-toggle-icon');

            if (icon) {
                icon.style.transform = open ? 'rotate(180deg)' : '';
            }
        }

        if (open) {
            chatUnreadCount = 0;
            updateChatUnread();
            scrollChatToBottom();
        }
    }

    function updateChatUnread() {
        if (!chatUnread) return;

        chatUnread.hidden = chatUnreadCount === 0;
        chatUnread.textContent = String(chatUnreadCount);
    }

    function scrollChatToBottom() {
        if (!chatMessages) return;

        chatMessages.scrollTop = chatMessages.scrollHeight;
    }

    function renderChatMessage(item) {
        if (!chatMessages || !item) return;

        if (chatEmpty) {
            chatEmpty.hidden = true;
        }

        const messageEl = document.createElement('div');
        messageEl.className = 'draw-chat-message';

        if (item.guess) {
            messageEl.classList.add('is-guess');
        }

        const header = document.createElement('div');
        header.className = 'draw-chat-message-header';

        const name = document.createElement('strong');
        name.textContent = item.name || 'Игрок';

        const time = document.createElement('time');

        if (item.timestamp) {
            const date = new Date(Number(item.timestamp));

            if (!Number.isNaN(date.getTime())) {
                time.textContent = date.toLocaleTimeString([], {
                    hour: '2-digit',
                    minute: '2-digit'
                });
            }
        }

        header.appendChild(name);
        header.appendChild(time);

        const body = document.createElement('div');
        body.className = 'draw-chat-message-text';
        body.textContent = item.text || '';

        messageEl.appendChild(header);
        messageEl.appendChild(body);

        chatMessages.appendChild(messageEl);

        while (chatMessages.children.length > 50) {
            chatMessages.removeChild(chatMessages.firstElementChild);
        }

        const isOpen = chat && chat.classList.contains('is-open');

        if (!isOpen) {
            chatUnreadCount++;
            updateChatUnread();
        }

        scrollChatToBottom();
    }

    function renderChatHistory(messages) {
        if (!chatMessages) return;

        chatMessages.innerHTML = '';

        if (chatEmpty) {
            chatMessages.appendChild(chatEmpty);
            chatEmpty.hidden = !(!messages || messages.length === 0);
        }

        (messages || []).forEach(function (item) {
            renderChatMessage(item);
        });

        scrollChatToBottom();
    }

    function sendChatMessage() {
        const text = guessInput ? guessInput.value.trim() : '';

        if (
            !text ||
            text.length > 200 ||
            !stompClient ||
            !stompClient.connected ||
            !roomId ||
            myRole !== 'guesser'
        ) {
            return;
        }

        stompClient.send(
            '/app/draw/' + roomId + '/chat',
            {},
            JSON.stringify({ text: text })
        );

        if (guessInput) {
            guessInput.value = '';
            guessInput.focus();
        }

        if (emojiPanel) {
            emojiPanel.hidden = true;
        }
    }

    function clearChatLocal() {
        if (chatMessages) {
            chatMessages.innerHTML = '';

            if (chatEmpty) {
                chatEmpty.hidden = false;
                chatMessages.appendChild(chatEmpty);
            }
        }

        chatUnreadCount = 0;
        updateChatUnread();

        if (guessInput) {
            guessInput.value = '';
        }

        setChatOpen(false);
    }

    // --------------------------------------------------
    // ROLE UI
    // --------------------------------------------------

    function updateRoleUI() {
        if (roleEl) {
            roleEl.textContent =
                myRole === 'painter'
                    ? '🎨 Художник'
                    : myRole === 'guesser'
                        ? '🕵️ Угадывающий'
                        : '';
        }

        if (chatGuessButton) {
            chatGuessButton.disabled = myRole !== 'guesser';
        }

        if (painterControls) {
            painterControls.hidden = myRole !== 'painter';
        }

        if (guessInput) {
            guessInput.disabled = myRole !== 'guesser';
            guessInput.placeholder = myRole === 'painter'
                ? 'Художник не может писать в чат'
                : 'Напишите сообщение...';
        }

        if (chatSendButton) {
            chatSendButton.disabled = myRole !== 'guesser';
        }

        if (emojiToggle) {
            emojiToggle.disabled = myRole !== 'guesser';
        }

        if (chatHint) {
            chatHint.textContent = myRole === 'painter'
                ? 'Вы художник. Можно читать сообщения, но нельзя писать.'
                : 'Отправляйте сообщения и пробуйте угадать слово.';
        }

        if (wordBanner) {
            wordBanner.hidden = myRole !== 'painter';
        }

        if (copyButton) {
            copyButton.hidden = !isRoomCreator;
        }

        const inRoom = Boolean(roomId && myRole);

        if (copyButton) {
            copyButton.hidden = !inRoom;
        }
        if (shareToggle) {
            shareToggle.hidden = !inRoom;
        }


        updatePauseUI();
    }

    function updatePlayersUI(players, playerCount, maxPlayers) {
        if (!playersEl) return;

        playersEl.innerHTML = '';

        (players || []).forEach(function (player) {
            const item = document.createElement('div');
            item.className = 'draw-player-item';

            if (player.isPainter) {
                item.classList.add('is-painter');
            }

            const name = document.createElement('span');
            name.textContent =
                (player.isPainter ? '🎨 ' : '🕵️ ') +
                (player.name || 'Игрок');

            const role = document.createElement('small');
            role.textContent = player.isPainter
                ? 'Художник'
                : 'Угадывает';

            item.appendChild(name);
            item.appendChild(role);
            playersEl.appendChild(item);
        });

        if (playerCountEl) {
            playerCountEl.textContent =
                (playerCount ?? players.length) +
                '/' +
                (maxPlayers ?? 6);
        }
    }

    // --------------------------------------------------
    // WEBSOCKET CONNECTION
    // --------------------------------------------------

    function connect(onConnected) {
        if (connecting) return;

        if (stompClient && stompClient.connected) {
            onConnected();
            return;
        }

        connecting = true;
        status.textContent = 'Подключаемся к серверу...';

        const socket = new SockJS('/ws-draw');

        stompClient = Stomp.over(socket);
        stompClient.debug = null;

        stompClient.connect(
            {},
            function () {
                connecting = false;

                stompClient.subscribe(
                    '/user/queue/draw',
                    function (msg) {
                        try {
                            handlePersonalMessage(JSON.parse(msg.body));
                        } catch (error) {
                            console.error(
                                'Ошибка личного сообщения:',
                                error
                            );
                        }
                    }
                );

                onConnected();
            },
            function (error) {
                connecting = false;
                status.textContent =
                    'Ошибка подключения. Обнови страницу.';

                console.error('WebSocket connection error:', error);
            }
        );
    }

    // --------------------------------------------------
    // PERSONAL MESSAGES
    // --------------------------------------------------

    function handlePersonalMessage(data) {
        switch (data.type) {
            case 'chat_history':
                renderChatHistory(data.messages || []);
                break;

            case 'room_created':
                isRoomCreator = true;
                roomId = data.roomId;
                myRole = data.role;

                enterRoom();
                updateRoleUI();
                break;

            case 'joined':
                isRoomCreator = false;
                roomId = data.roomId;
                myRole = data.role;

                enterRoom();
                updateRoleUI();
                break;

            case 'role_changed': {
                const previousRole = myRole;
                myRole = data.role;

                drawing = false;
                localLastPoint = null;
                remoteLastPoint = null;

                if (previousRole !== myRole && wordText) {
                    wordText.textContent = '';
                }

                updateRoleUI();

                if (wordBanner) {
                    wordBanner.hidden =
                        myRole !== 'painter' ||
                        !wordText ||
                        !wordText.textContent;
                }

                break;
            }

            case 'word':
                if (myRole === 'painter' && wordText && wordBanner) {
                    wordText.textContent = data.word || '';
                    wordBanner.hidden = false;
                }
                break;

            case 'left':
                if (roomId !== null) {
                    resetToLobby('Ты вышел из комнаты.');
                }
                break;

            case 'error':
                status.textContent =
                    data.message || 'Произошла ошибка.';

                playStatus.textContent =
                    data.message || 'Произошла ошибка.';

                if (lobby && !lobby.hidden && roomId) {
                    roomId = null;
                    subscribedRoomId = null;
                    myRole = null;
                    isRoomCreator = false;
                    gamePaused = false;

                    if (roomSubscription) {
                        roomSubscription.unsubscribe();
                        roomSubscription = null;
                    }

                    updateRoleUI();
                }
                break;
        }
    }

    // --------------------------------------------------
    // ENTER ROOM
    // --------------------------------------------------

    function enterRoom() {
        if (!roomId || !stompClient || !stompClient.connected) {
            status.textContent =
                'Не удалось подключиться к комнате.';
            return;
        }


        lobby.hidden = true;
        play.hidden = false;

        if (roomCodeEl) {
            roomCodeEl.textContent = roomId;
        }

        updateRoleUI();

        // Не подписываемся на одну комнату повторно.
        if (subscribedRoomId !== roomId) {
            if (roomSubscription) {
                roomSubscription.unsubscribe();
            }

            subscribedRoomId = roomId;

            roomSubscription = stompClient.subscribe(
                '/topic/draw/' + roomId,
                function (msg) {
                    try {
                        handleRoomMessage(JSON.parse(msg.body));
                    } catch (error) {
                        console.error(
                            'Ошибка сообщения комнаты:',
                            error
                        );
                    }
                }
            );
        }

        status.textContent = '';
    }

    // --------------------------------------------------
    // ROOM MESSAGES
    // --------------------------------------------------

    function handleRoomMessage(data) {
        switch (data.type) {
            case 'chat_message':
                renderChatMessage(data);
                break;

            case 'room_state':
                updatePlayersUI(
                    data.players || [],
                    data.playerCount,
                    data.maxPlayers || 6
                );

                if (data.playerCount >= 2) {
                    playStatus.textContent =
                        'В комнате ' + data.playerCount + ' игроков. Игра готова!';
                } else {
                    playStatus.textContent =
                        'Ожидаем ещё одного игрока...';
                }
                break;

            case 'round_started':
                gamePaused = false;
                eraserEnabled = false;

                if (eraserButton) {
                    eraserButton.setAttribute('aria-pressed', 'false');
                    eraserButton.textContent = '🩹 Ластик';
                }

                if (nextButton) {
                    nextButton.hidden = true;
                    nextButton.disabled = false;
                }

                clearCanvasLocal();
                startTimer(data.duration || 90);

                playStatus.textContent = 'Раунд начался!';
                updateRoleUI();
                break;

            case 'stroke':
                if (myRole === 'guesser') {
                    drawRemote(data);
                }
                break;

            case 'clear':
                clearCanvasLocal();
                break;

            case 'guess_result':
                if (data.correct) {
                    playStatus.textContent = '✅ Верно!';
                } else if (myRole === 'guesser' && !gamePaused) {
                    playStatus.textContent = '❌ Попробуй ещё';
                }
                break;

            case 'round_paused':
                gamePaused = true;
                stopTimer();

                if (typeof data.remainingSeconds === 'number') {
                    timeLeft = data.remainingSeconds;
                }

                if (timerEl) {
                    timerEl.textContent = Math.ceil(timeLeft);
                }

                drawing = false;
                localLastPoint = null;
                remoteLastPoint = null;

                playStatus.textContent = '⏸ Игра на паузе.';
                updatePauseUI();
                break;

            case 'round_resumed':
                gamePaused = false;

                if (typeof data.remainingSeconds === 'number') {
                    timeLeft = data.remainingSeconds;
                }

                playStatus.textContent = '▶ Игра продолжается!';
                startTimer(timeLeft);
                updatePauseUI();
                break;

            case 'round_won':
                gamePaused = false;
                stopTimer();

                drawing = false;
                localLastPoint = null;
                remoteLastPoint = null;

                playStatus.textContent =
                    '🎉 ' + (data.winner || 'Игрок') +
                    ' угадал слово: ' + (data.word || '');

                if (nextButton) {
                    nextButton.hidden = true;
                    nextButton.disabled = false;
                }

                updatePauseUI();
                break;

            case 'round_skipped':
                gamePaused = false;
                stopTimer();

                drawing = false;
                clearCanvasLocal();

                playStatus.textContent =
                    'Слово пропущено: ' + (data.word || '');

                updatePauseUI();
                break;

            case 'player_left':
                if (typeof data.playerCount === 'number') {
                    playStatus.textContent =
                        'Игрок вышел. В комнате осталось: ' +
                        data.playerCount + '/6';
                } else {
                    playStatus.textContent = 'Игрок отключился.';
                }

                updatePauseUI();
                break;

            case 'error':
                playStatus.textContent =
                    data.message || 'Ошибка игры.';
                break;
        }
    }

    // --------------------------------------------------
    // RESET TO LOBBY
    // --------------------------------------------------

    function resetToLobby(message) {
        stopTimer();

        drawing = false;
        gamePaused = false;
        eraserEnabled = false;

        localLastPoint = null;
        remoteLastPoint = null;

        if (roomSubscription) {
            roomSubscription.unsubscribe();
            roomSubscription = null;
        }

        roomId = null;
        myRole = null;
        subscribedRoomId = null;
        isRoomCreator = false;



        if (lobby) lobby.hidden = false;
        if (play) play.hidden = true;

        if (roomCodeEl) {
            roomCodeEl.textContent = '—';
        }

        if (wordText) {
            wordText.textContent = '';
        }

        if (wordBanner) {
            wordBanner.hidden = true;
        }

        if (timerEl) {
            timerEl.textContent = '90';
        }

        timeLeft = 90;

        if (nextButton) {
            nextButton.hidden = true;
            nextButton.disabled = false;
        }

        if (guessInput) {
            guessInput.value = '';
        }

        if (eraserButton) {
            eraserButton.setAttribute('aria-pressed', 'false');
            eraserButton.textContent = '🩹 Ластик';
        }

        clearCanvasLocal();
        updateRoleUI();
        clearChatLocal();

        status.textContent =
            message ||
            'Можно создать комнату или присоединиться к другой.';

        playStatus.textContent = '';

        updatePlayersUI([], 0, 6);
    }

    // --------------------------------------------------
    // SEND DRAWING STROKES
    // --------------------------------------------------

    function sendStroke(point, isStart) {
        if (
            gamePaused ||
            timeLeft <= 0 ||
            myRole !== 'painter' ||
            !roomId ||
            !stompClient ||
            !stompClient.connected
        ) {
            return;
        }

        stompClient.send(
            '/app/draw/' + roomId + '/stroke',
            {},
            JSON.stringify({
                type: 'stroke',
                x: point.x,
                y: point.y,
                start: Boolean(isStart),
                eraser: eraserEnabled
            })
        );
    }

    // --------------------------------------------------
    // CANVAS POINTER EVENTS
    // --------------------------------------------------

    canvas.addEventListener('pointerdown', function (e) {
        if (
            gamePaused ||
            timeLeft <= 0 ||
            myRole !== 'painter' ||
            !roomId
        ) {
            return;
        }

        e.preventDefault();

        const point = getCanvasPoint(e);
        if (!point) return;

        drawing = true;
        localLastPoint = null;

        if (canvas.setPointerCapture) {
            canvas.setPointerCapture(e.pointerId);
        }

        drawLocal(point, true);
        sendStroke(point, true);
    });

    canvas.addEventListener('pointermove', function (e) {
        if (
            gamePaused ||
            timeLeft <= 0 ||
            !drawing ||
            myRole !== 'painter'
        ) {
            return;
        }

        e.preventDefault();

        const point = getCanvasPoint(e);
        if (!point) return;

        drawLocal(point, false);
        sendStroke(point, false);
    });

    function finishDrawing(e) {
        drawing = false;
        localLastPoint = null;

        if (
            e &&
            canvas.hasPointerCapture &&
            canvas.hasPointerCapture(e.pointerId)
        ) {
            canvas.releasePointerCapture(e.pointerId);
        }
    }

    canvas.addEventListener('pointerup', finishDrawing);
    canvas.addEventListener('pointercancel', finishDrawing);

    canvas.addEventListener('lostpointercapture', function () {
        drawing = false;
        localLastPoint = null;
    });

    // --------------------------------------------------
    // CREATE ROOM
    // --------------------------------------------------

    if (createButton) {
        createButton.addEventListener('click', function () {
            if (connecting || roomId) return;

            status.textContent = 'Создаём комнату...';

            connect(function () {
                stompClient.send(
                    '/app/draw/create',
                    {},
                    JSON.stringify({})
                );
            });
        });
    }

    // --------------------------------------------------
    // JOIN ROOM
    // --------------------------------------------------

    if (joinButton) {
        joinButton.addEventListener('click', function () {
            const code = codeInput
                ? codeInput.value.trim().toUpperCase()
                : '';

            if (!code) {
                status.textContent = 'Введи код комнаты';
                return;
            }

            if (connecting || roomId) return;

            status.textContent = 'Подключаемся к комнате...';

            connect(function () {
                roomId = code;

                if (roomSubscription) {
                    roomSubscription.unsubscribe();
                    roomSubscription = null;
                }

                subscribedRoomId = roomId;

                roomSubscription = stompClient.subscribe(
                    '/topic/draw/' + roomId,
                    function (msg) {
                        try {
                            handleRoomMessage(JSON.parse(msg.body));
                        } catch (error) {
                            console.error(
                                'Ошибка сообщения комнаты:',
                                error
                            );
                        }
                    }
                );

                stompClient.send(
                    '/app/draw/' + roomId + '/join',
                    {},
                    JSON.stringify({})
                );
            });
        });
    }

    // --------------------------------------------------
    // CLEAR CANVAS
    // --------------------------------------------------

    if (clearButton) {
        clearButton.addEventListener('click', function () {
            if (
                gamePaused ||
                myRole !== 'painter' ||
                !roomId ||
                !stompClient ||
                !stompClient.connected
            ) {
                return;
            }

            clearCanvasLocal();

            stompClient.send(
                '/app/draw/' + roomId + '/clear',
                {},
                JSON.stringify({})
            );
        });
    }

    // --------------------------------------------------
    // ERASER
    // --------------------------------------------------

    if (eraserButton) {
        eraserButton.addEventListener('click', function () {
            if (
                gamePaused ||
                myRole !== 'painter' ||
                !roomId
            ) {
                return;
            }

            eraserEnabled = !eraserEnabled;

            eraserButton.setAttribute(
                'aria-pressed',
                String(eraserEnabled)
            );

            eraserButton.textContent = eraserEnabled
                ? '✏️ Карандаш'
                : '🩹 Ластик';

            playStatus.textContent = eraserEnabled
                ? 'Ластик включён.'
                : 'Карандаш включён.';
        });
    }

    // --------------------------------------------------
    // PAUSE / RESUME
    // --------------------------------------------------

    if (pauseButton) {
        pauseButton.addEventListener('click', function () {
            if (
                !roomId ||
                !myRole ||
                !stompClient ||
                !stompClient.connected
            ) {
                return;
            }

            stompClient.send(
                '/app/draw/' + roomId + '/pause',
                {},
                JSON.stringify({})
            );
        });
    }

    // --------------------------------------------------
    // SKIP WORD
    // --------------------------------------------------

    if (skipButton) {
        skipButton.addEventListener('click', function () {
            if (
                gamePaused ||
                myRole !== 'painter' ||
                !stompClient ||
                !stompClient.connected ||
                !roomId
            ) {
                return;
            }

            stompClient.send(
                '/app/draw/' + roomId + '/skip',
                {},
                JSON.stringify({})
            );
        });
    }

    // --------------------------------------------------
    // NEXT ROUND
    // --------------------------------------------------

    if (nextButton) {
        nextButton.addEventListener('click', function () {
            if (
                !roomId ||
                !stompClient ||
                !stompClient.connected ||
                nextButton.disabled
            ) {
                return;
            }

            nextButton.disabled = true;
            playStatus.textContent = 'Запускаем следующий раунд...';

            stompClient.send(
                '/app/draw/' + roomId + '/next',
                {},
                JSON.stringify({})
            );
        });
    }

    // --------------------------------------------------
    // COPY ROOM CODE
    // --------------------------------------------------

    const copyFeedback = game.querySelector('[data-draw-copy-feedback]');

    if (copyButton) {
        copyButton.addEventListener('click', async function () {
            const code = roomCodeEl?.textContent?.trim();

            if (!code || code === '—') {
                playStatus.textContent = 'Код комнаты ещё не получен.';
                return;
            }

            try {
                if (navigator.clipboard && window.isSecureContext) {
                    await navigator.clipboard.writeText(code);
                } else {
                    const temporaryInput = document.createElement('textarea');
                    temporaryInput.value = code;
                    temporaryInput.style.position = 'fixed';
                    temporaryInput.style.opacity = '0';
                    document.body.appendChild(temporaryInput);
                    temporaryInput.select();
                    const copied = document.execCommand('copy');
                    temporaryInput.remove();
                    if (!copied) throw new Error('Не удалось скопировать код');
                }

                if (copyFeedback) {
                    copyFeedback.textContent = 'Скопировано!';
                    copyFeedback.classList.add('is-visible');
                    setTimeout(() => {
                        copyFeedback.classList.remove('is-visible');
                    }, 2000);
                }

                playStatus.textContent = '✅ Код комнаты скопирован: ' + code;

            } catch (error) {
                console.error('Ошибка копирования кода:', error);
                playStatus.textContent = 'Не удалось скопировать. Код комнаты: ' + code;
            }
        });
    }

    // --------------------------------------------------
    // EXIT ROOM
    // --------------------------------------------------

    if (exitButton) {
        exitButton.addEventListener('click', function () {
            if (!roomId) {
                resetToLobby();
                return;
            }

            const leavingRoomId = roomId;

            if (stompClient && stompClient.connected) {
                stompClient.send(
                    '/app/draw/' + leavingRoomId + '/leave',
                    {},
                    JSON.stringify({})
                );
            }

            resetToLobby(
                'Ты вышел из комнаты. Можно создать новую.'
            );
        });
    }

    // --------------------------------------------------
    // CHAT EVENTS
    // --------------------------------------------------

    if (chatForm) {
        chatForm.addEventListener('submit', function (e) {
            e.preventDefault();
            sendChatMessage();
        });
    }

    if (chatToggle) {
        chatToggle.addEventListener('click', function () {
            if (!roomId) return; // чат доступен только в комнате
            const isOpen = chat && chat.classList.contains('is-open');
            setChatOpen(!isOpen);
        });
    }

    if (chatClose) {
        chatClose.addEventListener('click', function () {
            setChatOpen(false);
        });
    }

    if (emojiToggle && emojiPanel) {
        emojiToggle.addEventListener('click', function () {
            emojiPanel.hidden = !emojiPanel.hidden;
        });
    }

    if (emojiPanel && guessInput) {
        emojiPanel.addEventListener('click', function (e) {
            const button = e.target.closest('[data-draw-emoji]');
            if (!button) return;

            guessInput.value += button.dataset.drawEmoji;
            guessInput.focus();
        });
    }

    function getFriendsForShare() {
        const el = document.getElementById('friends-data');
        if (!el) return [];
        try {
            const parsed = JSON.parse(el.textContent || '[]');
            return Array.isArray(parsed) ? parsed : [];
        } catch (_) {
            return [];
        }
    }

    function showDrawShareFeedback(text) {
        if (!shareFeedbackEl) return;
        shareFeedbackEl.textContent = text;
        shareFeedbackEl.hidden = false;
        setTimeout(() => {
            shareFeedbackEl.hidden = true;
        }, 2200);
    }

    function getCsrfHeaders() {
        const metaToken = document.querySelector('meta[name="_csrf"]')?.content;
        const metaHeader = document.querySelector('meta[name="_csrf_header"]')?.content || 'X-CSRF-TOKEN';
        const inputToken = game.querySelector('.draw-csrf-token')?.value;
        const token = metaToken || inputToken;
        return token ? { [metaHeader]: token } : {};
    }

    async function sendRoomChallengeToFriend(friend, btn) {
        const code = roomId || roomCodeEl?.textContent?.trim();
        if (!code || code === '—') {
            showDrawShareFeedback('Сначала войдите в комнату.');
            return;
        }

        const gameId = game.dataset.gameId || shareWrapper?.dataset.gameId || '';
        const gameTitle = shareWrapper?.dataset.gameTitle || 'Рисуй и угадывай';

        const body = new URLSearchParams({
            friendId: String(friend.id),
            gameId: String(gameId),
            gameType: 'DRAW_AND_GUESS',
            roomCode: String(code),
            gameTitle: String(gameTitle)
        });

        btn.disabled = true;
        try {
            const res = await fetch('/friends/game-challenges/send', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    ...getCsrfHeaders()
                },
                body: body.toString()
            });

            showDrawShareFeedback(
                res.ok ? 'Вызов отправлен!' : 'Не удалось отправить вызов.'
            );
        } catch (_) {
            showDrawShareFeedback('Ошибка сети при отправке вызова.');
        } finally {
            btn.disabled = false;
        }
    }

    function renderFriendsPopover() {
        if (!friendsListEl) return;
        const friends = getFriendsForShare();
        friendsListEl.innerHTML = '';

        if (friends.length === 0) {
            const empty = document.createElement('p');
            empty.className = 'share-empty';
            empty.textContent = 'Список друзей пока пуст.';
            friendsListEl.appendChild(empty);
            return;
        }

        friends.forEach((friend) => {
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'share-friend-btn';

            const nameSpan = document.createElement('span');
            nameSpan.textContent = friend.displayName || friend.name || friend.username || 'Друг';

            const tag = document.createElement('small');
            tag.textContent = 'Вызов';

            btn.appendChild(nameSpan);
            btn.appendChild(tag);
            btn.addEventListener('click', (e) => {
                e.stopPropagation();
                sendRoomChallengeToFriend(friend, btn);
            });

            friendsListEl.appendChild(btn);
        });
    }

    function joinRoomByCode(rawCode) {
        const code = (rawCode || '').trim().toUpperCase();
        if (!code) {
            status.textContent = 'Введи код комнаты';
            return;
        }
        if (connecting || roomId) return;

        status.textContent = 'Подключаемся к комнате...';

        connect(function () {
            if (roomSubscription) {
                roomSubscription.unsubscribe();
                roomSubscription = null;
            }

            subscribedRoomId = code;
            roomSubscription = stompClient.subscribe(
                '/topic/draw/' + code,
                function (msg) {
                    try {
                        handleRoomMessage(JSON.parse(msg.body));
                    } catch (error) {
                        console.error('Ошибка сообщения комнаты:', error);
                    }
                }
            );

            stompClient.send(
                '/app/draw/' + code + '/join',
                {},
                JSON.stringify({})
            );
        });
    }

    if (shareToggle && sharePopover) {
        shareToggle.addEventListener('click', function (e) {
            e.stopPropagation();
            const nextHidden = !sharePopover.hidden;
            if (!nextHidden) {
                renderFriendsPopover();
            }
            sharePopover.hidden = nextHidden;
            shareToggle.setAttribute('aria-expanded', String(!nextHidden));
        });

        document.addEventListener('click', function (e) {
            if (!sharePopover.hidden && !e.target.closest('[data-draw-share-wrapper]')) {
                sharePopover.hidden = true;
                shareToggle.setAttribute('aria-expanded', 'false');
            }
        });
    }

    if (joinButton) {
        joinButton.addEventListener('click', function () {
            joinRoomByCode(codeInput ? codeInput.value : '');
        });
    }

    if (options && options.initialRoomCode) {
        if (codeInput) codeInput.value = options.initialRoomCode;
        joinRoomByCode(options.initialRoomCode);
    }

    const initialRoomCode = options && options.initialRoomCode
        ? String(options.initialRoomCode).trim().toUpperCase()
        : '';

    if (initialRoomCode) {
        if (codeInput) {
            codeInput.value = initialRoomCode;
        }
        joinRoomByCode(initialRoomCode);
    }

    // Начальное состояние кнопок.
    updateRoleUI();
}