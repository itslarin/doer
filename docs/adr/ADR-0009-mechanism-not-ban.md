---
id: ADR-0009
status: accepted
maturity: L1-outlined
updated: 2027-01-01
sources: [S1, Q-0012]
supersedes: []
---
# ADR-0009: механизм вместо запрета

В контексте двух одинаковых правок (мартингейл, противоположные ставки) — «конституция
не должна запрещать», мы решили зафиксировать размещение правил слоями:
Detector обнаруживает факт (Observation: OPPOSING_EXPOSURE, SOURCE_CONSENSUS,
LOSING_STREAK, EVENT_OVEREXPOSURE) → Policy/Strategy решает → Constitution ограничивает
числами. Ядро не содержит запретов на классы поведения. В текущем контуре реакции на
OPPOSING_EXPOSURE: {пропустить, уменьшить, принять обе}; хеджирование появится с
lay/cash-out без изменения ядра. Приняли: детекторы — плагины, их нужно версионировать.
