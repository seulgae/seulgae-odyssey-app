package com.seulgae.odyssey.app.ai

/** 붙여넣은 AI 답변에 문제가 있을 때 던진다. [errors]는 사용자에게 그대로 보여 줄 문장 목록이다. */
class PasteException(val errors: List<String>) : Exception(errors.joinToString("\n"))
