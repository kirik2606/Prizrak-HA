# RAK HA 5.3.0-rc.3 — исправление StarLine

Авторизация StarLine ID: GET application/getCode и application/getToken, POST user/login с HTTP-заголовком token, SHA1 пароля, CAPTCHA и SMS по опубликованному контракту. CAPTCHA отображается внутри приложения через HTTPS на identity host; коды передаются только при явном вводе. Добавлены ссылки на получение собственных App ID/Secret и документацию. Далее SLID → cookie slnet, сохранение только сессии. Новые профили из RC2 сохранены, все прямые подключения экспериментальны, альтернативный вход без ключей разработчика не добавлен.

Источники: https://developer.starline.ru/ ; https://gitlab.com/starline/openapi ; https://rapidapi.com/starline-starline-default/api/starline-telematics/playground/UserLogin . Полная JS-схема портала не доступна для чтения; не заявляем полного соответствия всех методов, авторизации живого аккаунта или проверки физического управления. Команды не изменялись.

Подписанное обновление поверх 5.3.0-rc.2, Integration 2.0.1 неизменна. CI API 29/35/36/37, синтетический запрос, проверка профилей и подписи. Предрелиз, не stable.
