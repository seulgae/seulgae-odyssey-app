package com.seulgae.odyssey.app.data

import androidx.room.TypeConverter
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.todo.Priority
import java.time.Instant
import java.time.LocalDate

/** Room이 저장할 수 있는 값으로 바꾸는 변환기. 시각은 epoch millis, 날짜는 ISO 문자열이다. */
class Converters {
    @TypeConverter
    fun instantToMillis(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun millisToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun dateToString(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun stringToDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun priorityToString(value: Priority): String = value.name

    @TypeConverter
    fun stringToPriority(value: String): Priority = Priority.valueOf(value)

    @TypeConverter
    fun spendKindToString(value: SpendKind): String = value.name

    @TypeConverter
    fun stringToSpendKind(value: String): SpendKind = SpendKind.valueOf(value)
}
