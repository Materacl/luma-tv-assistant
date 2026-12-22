"""One language per viewer process. Only local interface assets use the templates."""
import re

language = 'en'
MESSAGES = {
    'screen': ("TV screen", "Экран Android TV"),
    'loading': ("Loading screen…", "Получаю изображение…"),
    'stop_view': ("Stop viewing", "Остановить показ"),
    'start_view': ("Resume viewing", "Продолжить показ"),
    'refresh': ("Refresh interval", "Обновление"),
    'second': ("Every second", "Каждую секунду"),
    'three': ("Every 3 seconds", "Раз в 3 секунды"),
    'ten': ("Every 10 seconds", "Раз в 10 секунд"),
    'resolution': ("Resolution", "Разрешение"),
    'device_audio': ("Device audio", "Звук с устройства"),
    'sound': ("TV audio", "Звук ТВ"),
    'volume': ("TV volume on this computer", "Громкость ТВ на компьютере"),
    'fullscreen': ("Full screen", "Во весь экран"),
    'mic_off': ("Microphone off", "Микрофон выключен"),
    'mic': ("Computer microphone", "Микрофон компьютера"),
    'talk': ("Talk to Luma", "Говорить с Luma"),
    'hide': ("Viewing pauses when the tab is hidden. Images are never recorded.", "Скрытие вкладки приостанавливает показ. Изображение не записывается."),
    'frame': ("Frame at ", "Кадр в "),
    'lost': ("Cannot connect to Android TV", "Нет связи с Android TV"),
    'last': ("Last frame at ", "Последний кадр в "),
    'retry': ("Reconnecting…", "Повторяю подключение…"),
    'stopped': ("Viewing paused", "Показ остановлен"),
    'no_output': ("Could not enable audio output on this computer.", "Не удалось включить аудиовыход на ПК."),
    'starting': ("Starting…", "Включаю…"),
    'dimmed': ("Lowered", "Приглушён"),
    'quiet': ("Silent", "Тишина"),
    'audio_retry': ("TV audio interrupted. Turn it on again.", "Поток звука ТВ прервался. Включите звук ещё раз."),
    'you': ("You · ", "Вы · "),
    'tv': ("TV · ", "ТВ · "),
    'start_mic': ("Starting microphone…", "Включаю микрофон…"),
    'end': ("End conversation", "Завершить"),
    'slow': ("Connection timed out. Try again.", "Долгое подключение. Повторите попытку."),
    'connecting': ("Listening · Connecting", "Слушаю · подключаюсь"),
    'answering': ("Luma is speaking", "Luma отвечает"),
    'mic_quiet': ("No sound · Check your microphone", "Тихо · проверьте микрофон"),
    'listen': ("Listening", "Слушаю"),
    'minutes': (" min ", " мин "),
    'seconds': (" s", " с"),
    'idle': ("Silent · Ending in ", "Тишина · отключусь через "),
    'ended': ("Conversation ended. Microphone off.", "Сеанс завершён. Микрофон выключен."),
    'no_luma': ("Could not reach Luma on Android TV.", "Не удалось подключиться к Luma на Android TV."),
    'no_mic': ("Windows found no microphone", "Windows не нашла микрофон"),
    'summary': ("Speak as soon as you press the button. Luma sends your voice to OpenAI. Screen requests can include labels and individual screenshots. Press Esc to end the conversation, or wait for 15 seconds of silence.", "Говорите сразу после нажатия. Luma передаёт голос в OpenAI. Для работы с экраном по запросу передаются подписи и отдельные кадры. Через 15 секунд тишины или по Esc разговор завершится."),
    'audio_config': ("Could not load audio settings.", "Не удалось загрузить параметры звука."),
    'offline': ("Disconnected. Microphone off and buffer cleared.", "Нет соединения. Микрофон выключен, буфер очищен."),
    'no_signal': ("No microphone signal. Choose another Windows input.", "Нет сигнала от микрофона. Выберите другой вход Windows."),
    'unverified': ("Android TV did not confirm the command", "Android TV не подтвердил команду"),
    'busy': ("This source is already in use in another tab.", "Этот источник уже включён в другой вкладке."),
    'connection_lost': ("Lost connection to Luma on Android TV.", "Потеряна связь с приложением Luma на Android TV."),
    'unavailable': ("TV audio unavailable. Turn it on again.", "Звук ТВ недоступен. Включите его ещё раз."),
    'no_adb': ("Cannot connect to Android TV over ADB.", "Нет связи с Android TV по ADB."),
    'timeout': ("Timed out. Microphone off.", "Истекло время ожидания. Микрофон выключен."),
    'pause': ("Pause", "Пауза"),
    'play': ("Play", "Воспроизведение"),
    'next': ("Next", "Следующее"),
    'previous': ("Previous", "Предыдущее"),
    'paused': ("Paused", "На паузе"),
    'resumed': ("Playback resumed", "Воспроизведение продолжается"),
    'sent': ("Command sent. The player did not confirm a change.", "Команда отправлена, проигрыватель не подтвердил изменение"),
    'sent_suffix': (" · command sent", " · команда отправлена"),
    'key': ("Pressed ", "Нажата кнопка "),
    'unknown_volume': ("Could not determine audio status", "Не удалось определить состояние звука"),
    'muted': ("Muted", "Звук выключен"),
    'unmuted': ("Unmuted", "Звук включён"),
    'unavailable_app': ("App unavailable", "Приложение недоступно"),
    'opening': ("Opening app", "Приложение запускается"),
    'unsupported': ("Command unavailable", "Команда недоступна"),
    'no_answer': ("Android TV did not respond", "Android TV не ответил"),
}


def message(key):
    return MESSAGES[key][language == 'ru']


def asset(path):
    # All substitutions are fixed translations. User text and device names are never templates.
    content = path.read_text(encoding='utf-8')
    content = content.replace('{{lang}}', language)
    return re.sub(r'\{\{([a-z_]+)\}\}', lambda m: message(m[1]), content).encode('utf-8')
