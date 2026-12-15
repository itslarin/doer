# 2026-12-15 · 04 — инфраструктура скелета + инвентаризация репо

**Решили:** сверка репо с перепиской S0–S3: закрыты расхождения сборки (duplicate
executions, Flyway→Liquibase, TC 1.x→комментарий, webmvc, live-профиль на
`doer-venue-live`), datasource в application.yml, changelog разобран на infra/ledger,
ModularityTest починен (реально выполняются все 3 теста; корень импорта;
allowEmptyShould), jacoco 0.8.16 под JDK 25. Схема ledger: uuidv7 app-side PK +
commit_seq; конверт — единственная строка и глобальный якорь append-лока (исправлены
ADR-0006/0016, Model.kt: VenueLedgerEvent). Слиты реестры: STATE2-4 и questions2-4
удалены, questions.md = Q-0001…0030. Оформлены ADR-0001…0016 файлами. Гейт
кодогенерации в AGENTS.md разложен на Gate 0/1/M1 (ADR-0015). Создан 05-nfr.md
(каркас, числа ждут Q).

**Отложили:** перепрогон спайка для coverage-matrix.csv; код модулей
(catalog/feed/ledger/paper/replay) — следующая сессия.

**Следующий шаг:** сессия кода скелета по exit-критериям из STATE.md.
