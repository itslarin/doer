package com.example.doer.staking

import com.example.doer.staking.internal.application.DefaultStakingPolicyFactory

/**
 * Публичная фабрика политик сайзинга (`ADR-0027`).
 * Реализация — в `staking.internal.application`.
 */
fun defaultStakingPolicyFactory(): StakingPolicyFactory = DefaultStakingPolicyFactory()
