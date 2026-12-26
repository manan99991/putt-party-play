package com.handytools.app.tools.builder

import org.junit.Test

/** Writes down what the safety rule makes of lines today's rules already get right, to see which step it names. */
class SafetyGateCasesTest {
    @Test fun lines() {
        for (s in listOf("write out my recording, don't translate it", "make this photo smaller without losing quality", "hide the text but leave the faces alone", "convert my photo to png, not jpg")) {
            val r = Describe.read(s, answered = true) as? Describe.Said.Plan
            val ids = r?.let { SafetyGate.ids(it.chain) }.orEmpty()
            println("NEWWORK|gate|$s :: steps $ids :: ask ${SafetyGate.shouldAsk(s, ids)} :: blocked ${SafetyGate.blocked(s, ids)} :: settings ${r?.chain?.steps?.map { it.settings }}")
        }
    }
}
