fun main() {
    var pass = 0; var fail = 0
    for (name in listOf("builder.BuilderLogicTest", "builder.ReminderWordsTest", "builder.ReminderCorpusTest", "builder.PriceCorpusTest", "meds.RxLabelTest", "builder.PlannerSplitTest", "shield.ScamAITest", "shield.ScamCorpusTest", "shield.CallbackScamTest", "receipts.ReceiptRulesTest")) {
        val c = Class.forName("com.handytools.app.tools.$name")
        for (m in c.declaredMethods.filter { it.isAnnotationPresent(org.junit.Test::class.java) }.sortedBy { it.name }) {
            try { m.invoke(c.getDeclaredConstructor().newInstance()); pass++ } catch (e: java.lang.reflect.InvocationTargetException) { fail++; println("FAIL $name.${m.name}: ${e.targetException}") }
        }
    }
    println("passed $pass failed $fail")
}
