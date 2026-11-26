package net.averkhoglyad.commersant.core.domain.event

/**
 * Событие движка партии — уведомление о факте изменения состояния (ADR 0004,
 * change `add-month-events`).
 *
 * Поток событий не заменяет снимок `GameSession`: снапшот — источник истины, событие
 * доставляется at-most-once и не воспроизводится позднему подписчику.
 * Payload — структурированные данные без текстов, подписей и ссылок на UI.
 */
sealed interface GameEvent
