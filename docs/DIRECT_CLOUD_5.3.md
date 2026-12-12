# Прямые подключения 5.3.0-rc.1 (экспериментальный предрелиз)

Все прямые подключения экспериментальны. HA и TEC остаются без изменений. Android-код портирует проверенные форматы из RAK Car Integration v2.0.0-rc.2 (коммит 6fb2188f812fea06f7712879b40bc6a7d8bb1b82). Реальные учетные записи и физические команды не испытывались.

- StarLine: собственный App ID/Secret, StarLine ID, challenge CAPTCHA/MFA, SLID → SLNet; account-wide user_info, set_param. Без сохранения пароля/секрета приложения в session record. [Open API](https://starline.ru/open-api/).
- ZONT: X-ZONT-Client + личный токен, get_authtoken (Basic), v3 catalog + v1 devices/load_io, set_io_port. ok не доказывает доставку.
- Pandora: community API python-pandora-cas (MIT), /api/users/login, /api/devices, /api/updates, /api/devices/command; автоматическое получение токена через /oauth/token с разрешёнными данными OAuth-клиента и последующий /api/users/login. Не встраивать секрет приложения стороннего поставщика. Возможность входа только по логину и паролю без OAuth-данных клиента пока не подтверждена.
- Второй StarLine: Cheaterdev/starline-ha (публичный код 2018–2019, лицензия не указана) использовал старые /user/login и /device на starline-online.ru. Это не доказательство современной совместимости. На 11.12.2026 не подтверждены современный login/CAPTCHA/MFA и команды; не копировать код без лицензии, не использовать чужие app keys, не обходить проверку. Второй способ не входит в этот выпуск по решению владельца.

Транспорт, нормализация, UI, хранение профилей, foreground-опрос и виджеты реализованы; их совместимость с реальными облаками не подтверждена. Публикация только после обязательных CI и подписанного обновления. История новых прямых облачных подключений не реализована.

SMS: `SmsProtocol` включает существующие команды TEC, StarLine S96 v2/E96 v2 GSM по [руководству](https://help.starline.ru/books/starline-s96v2-e96v2-gsm/page/komandy-upravleniia-po-gsm), ZONT ZTC-200/300/700/800/900 по [руководству](https://support.microline.ru/index.php/Инструкция_по_эксплуатации_ZONT_ZTC). SMS команд управления обычными Pandora/PanDECT пока не подтверждены; DTMF и вызовы исключены по решению владельца. Отдельные модели GPS-маяков исследовать отдельно, не переносить их команды на сигнализации. Не декодировать новые ответы по правилам TEC. Нет отправки реальных SMS в CI.
