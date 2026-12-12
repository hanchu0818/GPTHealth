package id.harness.hcbridge.logic

import org.json.JSONArray

/** 将小米睡眠分期转换为 Health Connect 分期。映射来自上游实现。 */
object SleepStages {

    // Health Connect 的 SleepSessionRecord stage 常量（API 34+）
    const val HC_UNKNOWN = 0
    const val HC_AWAKE = 1
    const val HC_SLEEPING = 2
    const val HC_OUT_OF_BED = 3
    const val HC_LIGHT = 4
    const val HC_DEEP = 5
    const val HC_REM = 6

    data class Stage(val start: Long, val end: Long, val type: Int) {
        val minutes: Long get() = (end - start) / 60
    }

    fun mapXiaomiState(state: Int): Int = when (state) {
        2 -> HC_DEEP
        3 -> HC_LIGHT
        4 -> HC_REM
        5 -> HC_AWAKE
        else -> HC_UNKNOWN
    }

    /**
     * 从小米 payload 的 `items` 解析分期。
     *
     * - 按会话边界 [sessionStart]..[sessionEnd] 裁剪（云端偶尔把离床前后也塞进来）；
     * - 丢弃零长/负长段；
     * - 相邻且同类型的合并（HC 不介意多段，但碎段会让分期表格很难看）。
     */
    fun fromXiaomiItems(items: JSONArray?, sessionStart: Long, sessionEnd: Long): List<Stage> {
        if (items == null || items.length() == 0 || sessionEnd <= sessionStart) return emptyList()
        val raw = ArrayList<Stage>(items.length())
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val s = maxOf(o.optLong("start_time", 0), sessionStart)
            val e = minOf(o.optLong("end_time", 0), sessionEnd)
            if (s <= 0 || e <= s) continue
            raw.add(Stage(s, e, mapXiaomiState(o.optInt("state", -1))))
        }
        raw.sortBy { it.start }
        val out = ArrayList<Stage>(raw.size)
        for (st in raw) {
            val last = out.lastOrNull()
            if (last != null && last.type == st.type && st.start <= last.end) {
                out[out.size - 1] = last.copy(end = maxOf(last.end, st.end))
            } else {
                out.add(st)
            }
        }
        return out
    }

    /** 各阶段分钟数（日志/验收用）。 */
    fun minutesByType(stages: List<Stage>): Map<Int, Long> {
        val acc = LinkedHashMap<Int, Long>()
        for (s in stages) acc[s.type] = (acc[s.type] ?: 0L) + s.minutes
        return acc
    }

    fun name(type: Int): String = when (type) {
        HC_AWAKE -> "awake"
        HC_SLEEPING -> "sleeping"
        HC_OUT_OF_BED -> "out_of_bed"
        HC_LIGHT -> "light"
        HC_DEEP -> "deep"
        HC_REM -> "rem"
        else -> "unknown"
    }
}
