---
id: GLOSSARY-DETECT
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0009]
open_questions: []
---

# Глоссарий: `CAP-DETECT` (обнаружение фактов)

Пакета и реализации пока нет (`CAP-DETECT` в карте возможностей — план).

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `Detector` | Обнаружитель | Плагин, обнаруживающий факт о состоянии портфеля или потока. Не запрещает, не решает | обнаружитель серии поражений → `LOSING_STREAK`; обнаружитель встречной экспозиции → `OPPOSING_EXPOSURE` |
| `Observation` | Наблюдение | Нейтральный обнаруженный факт: `OPPOSING_EXPOSURE`, `SOURCE_CONSENSUS`, `LOSING_STREAK`, `EVENT_OVEREXPOSURE` | `LOSING_STREAK` (5 подряд); `SOURCE_CONSENSUS` (3 автора); `EVENT_OVEREXPOSURE` |
