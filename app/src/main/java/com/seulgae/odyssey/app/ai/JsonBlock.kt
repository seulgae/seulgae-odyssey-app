package com.seulgae.odyssey.app.ai

/** AI 답변에서 JSON 본문만 골라 내는 공용 추출기. 하루 회고(피드백)와 한 번에 넣기가 함께 쓴다. */
object JsonBlock {
    private val block = Regex("```(?:json)?\\s*\\n(.*?)\\n\\s*```", RegexOption.DOT_MATCHES_ALL)

    /**
     * CRLF를 LF로 바꾼 뒤, ```json(또는 ```) 블록이 있으면 첫 블록 안을,
     * 없으면 첫 `{`부터 마지막 `}`까지를 돌려준다. 둘 다 없으면 null.
     */
    fun extract(raw: String): String? {
        val text = raw.replace("\r\n", "\n")
        block.find(text)?.let { return it.groupValues[1] }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }
}
