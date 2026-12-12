# Аудит контрактов поставщиков

StarLine: https://developer.starline.ru/ ; https://github.com/home-assistant/core/issues/108146 (user_info, controls, ts_activity); https://github.com/HuaweiDonor/zepp-starline ; https://github.com/sfominx/starline (форматы отдельных команд). Home Assistant Core StarLine binary_sensor.py (run = ignition, r_start = remote start), switch.py (ign = engine control). Независимые реализации не являются официальной спецификацией. Команды выбираются из controls собственного автомобиля; при отсутствии capabilities или свежей активности команда недоступна. SLID → SLNet; запрет повторной отправки. Лимит запросов учитывается локально, но общий лимит аккаунта между Android, HA и официальным приложением не гарантируется. OBD Android ещё не реализован; HA опрашивает его только при заявленной поддержке. Статус r_start не является доказательством работы двигателя.

ZONT: https://zont-online.ru/api/docs/ ; https://my.zont.online/api ; admin@zont.online (контакт API). Документированные guard-state enabled/disabled, auto-ignition state engine/disabled; ok не подтверждает доставку. Проверенный формат сохранён.

Pandora: https://github.com/alryaz/python-pandora-cas/tree/v0.0.16 ; enums.CommandID: 1/2/4/8. Официальный публичный контракт не найден. apps@alarmtrade.ru — поддержка Pandora Connect. TEC: https://tecel.ru/support/use/docs/ ; https://github.com/dsultanr/prizrak-ha-integration ; support@tecel.ru — поддержка. Публичный контракт SignalR не подтверждён.

Все прямые подключения экспериментальны. Реальных аккаунтов/автомобилей не испытывали; запрос поддержки не отправлялся.
