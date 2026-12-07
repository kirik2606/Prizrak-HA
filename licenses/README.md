# Лицензии библиотек RAK HA

Прямые зависимости, объявленные в app/build.gradle:

| Компонент | Версия | Лицензия / исходный проект |
| --- | --- | --- |
| AndroidX WorkManager | 2.9.1 | Apache-2.0 — https://github.com/androidx/androidx |
| OkHttp | 4.12.0 | Apache-2.0 — https://github.com/square/okhttp |
| AndroidX Window | 1.3.0 | Apache-2.0 — https://github.com/androidx/androidx |
| AndroidX Core | 1.13.1 | Apache-2.0 — https://github.com/androidx/androidx |
| AndroidX Annotation | 1.8.2 | Apache-2.0 — https://github.com/androidx/androidx |

Транзитивные зависимости разрешаются Gradle во время сборки. Задача :app:generateDependencyNotices формирует перечень фактических версий, сведения из Maven POM, тексты LICENSE/NOTICE/COPYRIGHT из JAR/AAR (включая вложенные JAR), полный текст Apache-2.0 и CycloneDX SBOM. Перечень включается в APK и публикуется с релизом. Неизвестная лицензия бинарной зависимости останавливает сборку до проверки. Отдельные лицензии и уведомления сторонних авторов сохраняются. Метаданные POM и автоматический сбор уведомлений не заменяют ручную проверку условий и исходных NOTICE, если они не вошли в артефакт.

Полный текст Apache-2.0: [Apache-2.0.txt](Apache-2.0.txt).
Лицензия проекта: [MIT](../LICENSE). Заимствованная интеграция: [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md).
