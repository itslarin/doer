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

| Термин (идентификатор) | Русский термин | Определение |
|---|---|---|
| `Detector` | Обнаружитель | Плагин, обнаруживающий факт о состоянии портфеля или потока. Не запрещает, не решает |
| `Observation` | Наблюдение | Нейтральный обнаруженный факт: `OPPOSING_EXPOSURE`, `SOURCE_CONSENSUS`, `LOSING_STREAK`, `EVENT_OVEREXPOSURE` |
