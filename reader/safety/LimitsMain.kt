// Kit helper: java -jar limits.jar model-folder answers.tsv safety/limits.txt > scores.tsv (the phone sums, so the kit scores what ships).
import com.handytools.app.tools.builder.OwnReader
import java.io.File
fun main(a: Array<String>) { val r = OwnReader(File(a[0], "reader.bin").inputStream(), File(a[0], "pieces.tsv").inputStream(), File(a[0], "labels.txt").inputStream()); r.loadLimits(File(a[2]).readText())
    File(a[1]).forEachLine { l -> val p = l.split("\t"); println(p[0] + "\t" + "%.6f".format(r.read(p[3]).limits)) } }
