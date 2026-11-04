package net.averkhoglyad.chess.manager.core.util

//import org.slf4j.Logger
//import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.LocalDate
import java.time.Period
import java.util.*
import java.util.stream.*
import kotlin.streams.asSequence

// Slf4j
//interface Slf4j<R> {
//    operator fun getValue(thisRef: R, property: KProperty<*>): Logger
//}
//
//fun slf4j(): Slf4j<Any> = object : Slf4j<Any> {
//    override operator fun getValue(thisRef: Any, property: KProperty<*>): Logger = LoggerFactory.getLogger(thisRef::class.java)
//}
//
//fun slf4j(name: String): Slf4j<Any?> = object : Slf4j<Any?> {
//    override operator fun getValue(thisRef: Any?, property: KProperty<*>): Logger = LoggerFactory.getLogger(name)
//}
//
//fun slf4j(clazz: KClass<*>): Slf4j<Any?> = object : Slf4j<Any?> {
//    override operator fun getValue(thisRef: Any?, property: KProperty<*>): Logger = LoggerFactory.getLogger(clazz.java)
//}

// HEX/BIN
fun Long.toHex(): String = java.lang.Long.toHexString(this)

fun Long.toBin(): String = java.lang.Long.toBinaryString(this)

fun Int.toHex(): String = java.lang.Integer.toHexString(this)
fun Int.toBin(): String = java.lang.Integer.toBinaryString(this)

// Collections
inline fun <reified E : Enum<E>> emptyEnumSet(): EnumSet<E> = EnumSet.noneOf(E::class.java)

inline fun <reified E : Enum<E>> enumSetOf(vararg elements: E): EnumSet<E> = if (elements.isNotEmpty()) EnumSet.of(elements[0], *elements) else emptyEnumSet()
inline fun <reified E : Enum<E>> enumSetAll(): EnumSet<E> = EnumSet.allOf(E::class.java)

inline fun <reified K : Enum<K>, V : Any> emptyEnumMap(): EnumMap<K, V> = EnumMap<K, V>(K::class.java)
inline fun <reified K : Enum<K>, V : Any> enumMapOf(pair: Pair<K, V>): EnumMap<K, V> = EnumMap<K, V>(K::class.java).apply { this[pair.first] = pair.second }
inline fun <reified K : Enum<K>, V : Any> enumMapOf(vararg pairs: Pair<K, V>): EnumMap<K, V> = EnumMap<K, V>(K::class.java).apply { pairs.forEach { pair -> this[pair.first] = pair.second } }

// Stream API
inline fun <T> Stream<T>.toSet(): Set<T> = this.collect(Collectors.toSet())

inline fun IntStream.toSet(): Set<Int> = this.asSequence().toSet()
inline fun LongStream.toSet(): Set<Long> = this.asSequence().toSet()
inline fun DoubleStream.toSet(): Set<Double> = this.asSequence().toSet()

inline fun <T> Stream<T>.toCollection(crossinline factory: () -> Collection<T>): Collection<T> = this.collect(Collectors.toCollection { factory() })
inline fun IntStream.toCollection(crossinline factory: () -> MutableCollection<Int>): Collection<Int> = this.asSequence().toCollection(factory())
inline fun LongStream.toCollection(crossinline factory: () -> MutableCollection<Long>): Collection<Long> = this.asSequence().toCollection(factory())
inline fun DoubleStream.toCollection(crossinline factory: () -> MutableCollection<Double>): Collection<Double> = this.asSequence().toCollection(factory())

inline fun <T> Iterator<T>.asIterable(): Iterable<T> {
    return object : Iterable<T> {
        override fun iterator(): Iterator<T> = this@asIterable
    }
}

inline fun <T> Iterator<T>.stream(): Stream<T> = this.asIterable().stream()
inline fun <T> Iterable<T>.stream(): Stream<T> = this.spliterator().stream()
inline fun <T> Spliterator<T>.stream(): Stream<T> = StreamSupport.stream(this, false)

// NOOPs
val noop0: () -> Unit = {}
val noop1: (_1: Any?) -> Unit = {}
val noop2: (_1: Any?, _2: Any?) -> Unit = { _, _ -> }
val noop3: (_1: Any?, _2: Any?, _3: Any?) -> Unit = { _, _, _ -> }
val noop4: (_1: Any?, _2: Any?, _3: Any?, _4: Any?) -> Unit = { _, _, _, _ -> }
val noop5: (_1: Any?, _2: Any?, _3: Any?, _4: Any?, _5: Any?) -> Unit = { _, _, _, _, _ -> }
val noop6: (_1: Any?, _2: Any?, _3: Any?, _4: Any?, _5: Any?, _6: Any?) -> Unit = { _, _, _, _, _, _ -> }
val noop7: (_1: Any?, _2: Any?, _3: Any?, _4: Any?, _5: Any?, _6: Any?, _7: Any?) -> Unit = { _, _, _, _, _, _, _ -> }
val noop8: (_1: Any?, _2: Any?, _3: Any?, _4: Any?, _5: Any?, _6: Any?, _7: Any?, _8: Any?) -> Unit = { _, _, _, _, _, _, _, _ -> }

// Temporal
val Long.nanos: Duration get() = Duration.ofNanos(this)
val Long.millis: Duration get() = Duration.ofMillis(this)
val Long.seconds: Duration get() = Duration.ofSeconds(this)
val Long.minutes: Duration get() = Duration.ofMinutes(this)
val Long.hours: Duration get() = Duration.ofHours(this)

val Int.nanos: Duration get() = Duration.ofNanos(this.toLong())
val Int.millis: Duration get() = Duration.ofMillis(this.toLong())
val Int.seconds: Duration get() = Duration.ofSeconds(this.toLong())
val Int.minutes: Duration get() = Duration.ofMinutes(this.toLong())
val Int.hours: Duration get() = Duration.ofHours(this.toLong())

val Int.days: Period get() = Period.ofDays(this)
val Int.weeks: Period get() = Period.ofWeeks(this)
val Int.months: Period get() = Period.ofMonths(this)
val Int.years: Period get() = Period.ofYears(this)

// LocalDate operators
operator fun LocalDate.inc(): LocalDate = this + 1.days
operator fun LocalDate.dec(): LocalDate = this - 1.days
