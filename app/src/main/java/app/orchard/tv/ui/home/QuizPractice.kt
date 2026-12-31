package app.orchard.tv.ui.home

/** Generate the answer and distractors from the same quantities, with bounded TV labels. */
internal object QuizPractice {
    private fun MutableList<QuizQuestion>.ask(stage: Int, prompt: String, answer: Int, topic: Int = 1, unit: String = "",
                                              bounds: IntRange? = null) {
        val early = stage == 1 || stage == QuizOptions.INTRO
        // Vary the distance and sign so the correct value is not always in the middle.
        val hash = prompt.hashCode()
        val offset = 1 + (hash and 3)
        val delta = if (early) 1 else (kotlin.math.abs(answer) / 10).coerceIn(1, 12)
        val shifts = if (hash and 4 == 0) intArrayOf(1, -1, offset + 1, -2, 2, 3)
            else intArrayOf(-1, -2, -offset - 2, 1, 2, 3)
        // Stop after three valid distractors. Building a grade should not allocate
        // an intermediate list and a boxed-number set for every calculation.
        val choices = ArrayList<String>(4)
        choices += "$answer$unit"
        for (shift in shifts) {
            val value = answer + shift * delta
            if (value < 0 && stage !in 6..8) continue
            val text = "$value$unit"
            if (text !in choices) choices += text
            if (choices.size == 4) break
        }
        // Retain valid existing options. If a distractor is outside its physical domain,
        // replace the set with nearby values within the question's range.
        if (bounds != null && choices.any { it.toInt() !in bounds }) {
            val start = (answer - (hash and 3)).coerceIn(bounds.first, bounds.last - 3)
            choices.clear()
            choices += answer.toString()
            for (v in start..start + 3) if (v != answer) choices += v.toString()
        }
        add(QuizQuestion(prompt, choices, setOf(0),
            if (early) 1 else if (stage < 5) 2 else 3, stage, topic))
    }

    private val introShapes = listOf("★", "●", "▲", "■")
    private val shapes = listOf("●", "▲", "★", "■")

    private fun MutableList<QuizQuestion>.counting(grade: Int) {
        for ((index, left) in shapes.withIndex()) {
            if (index >= (if (grade == QuizOptions.INTRO) 3 else 2)) break
            val right = shapes[(index + 1) % shapes.size]
            for (a in 1..3) for (b in 1..3) {
                val picture = left.repeat(a) + " " + right.repeat(b)
                if (grade == QuizOptions.INTRO) {
                    ask(grade, "看一看：$picture，左边那一组有几个图形？", a)
                    ask(grade, "合起来数一数：$picture，一共有几个图形？", a + b)
                } else {
                    val card = left.repeat(a) + " " + right.repeat(b + 1)
                    ask(grade, "比一比：$card，两组图形的个数相差几？", kotlin.math.abs(a - b - 1))
                }
            }
        }
        if (grade == QuizOptions.INTRO) {
            for (n in 1..5) {
                ask(grade, "从一开始往后数，$n 的后面紧跟着几？", n + 1)
                ask(grade, "从一开始往后数，${n + 1} 的前面紧挨着几？", n)
            }
            ask(grade, "池塘里有 3 只小鸭，游走 2 只，还剩几只？", 1)
            ask(grade, "树上有 3 个苹果，摘下 2 个，还剩几个？", 1)
            ask(grade, "草地上有 3 只小羊，又跑来 2 只，一共有几只？", 5)
        }
        if (grade == 1) for (n in 1..3) {
            ask(grade, "每只小鸭有两只脚，$n 只小鸭一共有几只脚？", 2*n)
            ask(grade, "两只小兔平分 ${n*2} 根胡萝卜，每只分到几根？", n)
        }
    }

    /** All pairs come from this grade's actual card counts, so a distractor always has audio. */
    private fun cardChoices(blue: Int, red: Int): List<String> {
        val fractions = ArrayList<Pair<Int, Int>>(4)
        fun offer(b: Int, r: Int) {
            if (fractions.size == 4 || b !in 1..12 || r !in 1..5) return
            val total = b + r
            if (fractions.none { (num, den) -> r * den == num * total }) fractions += r to total
        }
        offer(blue, red)
        // Prefer the same denominator. For small decks or edge counts, perturb just one colour.
        for (d in intArrayOf(-1, 1, -2, 2, -3, 3)) offer(blue - d, red + d)
        for (d in intArrayOf(-1, 1, -2, 2)) {
            offer(blue + d, red)
            offer(blue, red + d)
        }
        return fractions.map { (num, den) -> "$num/$den" }
    }

    fun math(grade: Int) = buildList {
        if (grade == QuizOptions.INTRO || grade == 1) counting(grade)
        val intro = QuizOptions.INTRO
        for (n in 1..6) {
            if (grade == intro) for (symbol in introShapes) ask(intro, "数一数，图中有几个图形？ " + symbol.repeat(n), n)
            if (grade == intro) ask(intro, "小猫有 $n 条鱼，又得到一条，现在有几条？", n + 1)
            if (grade == intro) ask(intro, "手中有 $n 朵花，送出一朵，还剩几朵？", n - 1)
        }
        var sumIndex = 0
        if (grade == 1) for (a in 1..9) for (b in 1..10-a) {
            if (sumIndex++ % 2 != 0) continue
            ask(1, "篮里有 $a 个梨，放入 $b 个后有几个？", a + b)
            ask(1, "一共 ${a+b} 颗糖，拿走 $b 颗还剩几颗？", a)
            ask(1, "小火车有 $a 节车厢，再接 $b 节，共几节？", a + b)
        }
        if (grade == 1 || grade == intro) return@buildList
        if (grade == 2) for (hour in 1..11 step 2) {
            ask(grade, "钟面上是 $hour 时整，再过一小时是几时整？", hour + 1, bounds = 1..12)
            ask(grade, "从 $hour 时整到当天的正午十二时整，还要几小时？", 12 - hour, bounds = 1..11)
        }
        if (grade == 2) for (a in 1..19) for (b in 1..20-a) {
            if (sumIndex++ % 19 != 0) continue
            ask(2, "凑成 ${a+b}，已经有 $a，还缺几？", b)
            ask(2, "原有 ${a+b} 枚邮票，寄信用了 $b 枚，还剩几枚？", a)
        }
        if (grade == 2) for (a in 2..8 step 2) {
            val b = 11 - a
            ask(2, "课桌排成 $a 行，每行 $b 张，一共多少张？", a*b)
            ask(2, "把 ${a*b} 只纸鹤平均分给 $a 人，每人几只？", b, bounds = 1..12)
        }
        // Stable slices of the previous permutations preserve the original prompts and answers.
        if (grade == 3 || grade == 4) for (a in 11..48) for (b in 2..9) {
            val first = ((a - 11) * 8 + b - 2) * 169 % 304
            val second = (first + 101) % 304
            val third = (first + 202) % 304
            if (grade == 3 && first < 15) ask(3, "图书角有 $b 层，每层摆 $a 本书，共摆多少本？", a*b)
            if (grade == 3 && second < 15) ask(3, "${a*b+1} 人乘车，每车限坐 $a 人，至少要几辆车？", b+1, bounds = 1..12)
            if (grade == 3 && third < 15) ask(3, "长方形长 $a 厘米、宽 $b 厘米，周长多少厘米？", 2*(a+b))
            if (grade == 4 && first < 5) ask(4, "平行四边形的底为 $a 米，对应高为 $b 米，面积多少平方米？", a*b)
            if (grade == 4 && second < 5) ask(4, "一条路长 ${a*(b+1)} 米，已走全长的 $b/${b+1}，还剩多少米？", a)
            if (grade == 4 && third < 5) ask(4, "三个数 $a、${a+b}、${a+2*b} 的平均数是多少？", a+b)
        }
        if (grade in 6..8) for (a in 2..30) for (b in 2..12) {
            val first = ((a - 2) * 11 + b - 2) * 169 % 319
            val second = (first + 106) % 319
            val third = (first + 212) % 319
            if (grade == 6 && first in 50..71) ask(6, "若 ${b}x − $a ＝ ${a*b-a}，求 x。", a)
            if (grade == 6 && second in 40..61) ask(6, "计算 (−$a) × $b ＋ 1。", 1-a*b)
            if (grade == 6 && third in 95..116) ask(6, "数轴上，−$a 与 $b 之间的距离是多少？", a+b)
            if (grade == 7 && first in 150..171) ask(7, "点 ($a，${a*b+1}) 在直线 y ＝ kx ＋ 1 上，求 k。", b)
            if (grade == 7 && second in 70..91) ask(7, "矩形周长 ${2*(a+b)} 厘米，一边 $b 厘米，面积多少平方厘米？", a*b, bounds = 1..Int.MAX_VALUE)
            if (grade == 7 && third in 171..192) ask(7, "化简根式后求值：√${a*a} ＋ √${b*b}。", a+b, bounds = 1..Int.MAX_VALUE)
            if (grade == 8 && first in 108..129) ask(8, "抛物线 y ＝ −(x ＋ $a)² ＋ $b 的最大值是多少？", b)
            // Keep only one ordering of the roots. 27 sampled slots yield 22 distinct equations.
            if (grade == 8 && a >= b && second < 27) ask(8, "方程 x² − ${a+b}x ＋ ${a*b} ＝ 0 的两根之和是多少？", a+b)
            if (grade == 8 && third in 95..116) ask(8, "相似图形对应边长比为 1∶$b，小图周长 $a 厘米，大图周长多少厘米？", a*b, bounds = 1..Int.MAX_VALUE)
        }
        val practiceCount = when (grade) { 2 -> 8; 3 -> 15; 4 -> 5; else -> 22 }
        for (n in 1..12) for (m in 1..5) {
            if (((n - 1) * 5 + m - 1) * 11 % 60 >= practiceCount) continue
            val price = n + m
            if (grade == 2) ask(2, "带了 ${price+n} 元，买一支 $m 元的笔和一本 $n 元的书，剩几元？", n)
            if (grade == 3) ask(3, "从上午 $m 时 50 分到上午 ${m+1} 时 $n 分，共几分钟？", 10+n)
            if (grade == 4) ask(4, "一盒有 $n 排，每排 $m 块，每块重 25 克。整盒糖重多少克？", n*m*25)
            if (grade == 6) ask(6, "每袋豆子重 ${n*50} 克，${m+1} 袋共重多少？", n*50*(m+1), unit = " 克")
            if (grade == 7) ask(7, "四次用时分别为 $n、${n+m}、${n+m}、${n+2*m} 秒，中位数是几秒？", n+m, bounds = n..maxOf(n + 3, n + 2 * m))
            if (grade == 8) add(QuizQuestion(
                "有 $n 张蓝卡和 $m 张红卡，随机抽一张，抽到红卡的概率是多少？",
                cardChoices(n, m), setOf(0), 3, 8, 1
            ))
        }
        if (grade == 4) for (a in 2..9) for (b in 1 until a) {
            add(QuizQuestion("多选：与 $b/$a 大小相等的是哪些？",
                listOf("${b*2}/${a*2}", "${b+1}/$a", "${b*3}/${a*3}", "$b/${a+1}"), setOf(0,2), 2,4,1))
        }
    }

    private fun MutableList<QuizQuestion>.patterns(grade: Int) {
        val simple = grade == QuizOptions.INTRO
        fun tile(prompt: String, answer: String) {
            add(QuizQuestion(prompt, shapes, setOf(shapes.indexOf(answer)), 1, grade, QuizOptions.LOGIC))
        }
        var permutation = 0
        for (a in shapes) for (b in shapes) for (c in shapes) {
            if (a == b || b == c || a == c) continue
            val d = shapes.first { it != a && it != b && it != c }
            val row = listOf(a,b,c,d)
            val line = row.joinToString(" ")
            val slot = permutation++
            run {
                val i = (slot + slot / 4) % row.size
                if (simple) tile("看一看：$line，从左数第 ${i+1} 个是什么图形？", row[i])
                else tile("看一看：$line，从右数第 ${i+1} 个是什么图形？", row[row.lastIndex - i])
            }
            run {
                val pos = 1 + slot % 2
                if (simple) tile("排排队：$line，紧挨着 ${row[pos]} 右边的是哪个图形？", row[pos+1])
                else tile("排排队：$line，紧挨着 ${row[pos]} 左边的是哪个图形？", row[pos-1])
            }
            val sequence = if (simple) listOf(a,b,c) else when (slot % 3) {
                0 -> listOf(a,b,b,c)
                1 -> listOf(a,a,b,c)
                else -> listOf(a,b,c,c)
            }
            val missing = if (simple) 2 - slot % 3 else listOf(3,0,1)[slot % 3]
            val next = sequence.toMutableList().apply { set(missing, "□") }
            val rule = if (simple) "每三个一组重复" else "每四个一组重复"
            tile("$rule：${(sequence + next).joinToString(" ")}", sequence[missing])
        }
    }

    fun logic(grade: Int) = buildList {
        if (grade == QuizOptions.INTRO || grade == 1) patterns(grade)
        for ((stage, max) in listOf(QuizOptions.INTRO to 3, 1 to 5, 2 to 6)) {
            if (stage != grade) continue
            for (n in 1..max) for (m in 1..max) {
                val left = "●".repeat(n)
                val right = "★".repeat(m)
                val prompt = when (stage) {
                    QuizOptions.INTRO -> "$left $right  哪种图形更多？"
                    1 -> "$left $right  哪种图形更少？"
                    else -> "$left $right  哪种图形需要补上才能一样多？"
                }
                val options = listOf("圆点","星星", if (stage == 2) "不用补" else "一样多", "无法判断")
                val index = if (n == m) 2 else if ((n > m) == (stage == QuizOptions.INTRO)) 0 else 1
                add(QuizQuestion(prompt, options, setOf(index),1,stage,5))
            }
        }
        for (a in shapes) for (b in shapes) if (a != b) {
            if (grade == QuizOptions.INTRO) add(QuizQuestion("按规律接着摆：$a $b $a $b □",listOf(a,b) + (shapes - a - b),setOf(0),1,QuizOptions.INTRO,5))
            if (grade == 1) add(QuizQuestion("按整组重复：$a $a $b $a $a □",listOf(b,a) + (shapes - a - b),setOf(0),1,1,5))
        }
        for (n in 1..6) {
            val line = "●".repeat(n) + "★" + "●".repeat(7-n)
            if (grade == 1) ask(1, "$line 从左数，星星排第几？", n+1,5, bounds = 1..8)
            if (grade == 2) ask(2, "$line 从右数，星星排第几？", 8-n,5, bounds = 1..8)
        }
        if (grade == 1 || grade == QuizOptions.INTRO) return@buildList
        val starts = if (grade == 2) 1..12 step 4 else 1..12 step 2
        for (start in starts) for (step in 1..6) {
            fun series(rule: String, f: (Int) -> Int) {
                val numbers = (0..3).joinToString("、") { f(it).toString() }
                ask(grade,"$rule：$numbers，下一个数是多少？",f(4),5)
            }
            when (grade) {
                2 -> series("每次加同一个数") { start + step*it }
                3 -> series("先加 $step 再加 1，交替进行") { start + step*((it+1)/2) + it/2 }
                4 -> series("每次乘同一个整数") { start * (1..it).fold(1) { v,_ -> v*(step+1) } }
                6 -> series("每次先乘 2 再减 $step") { (start-step)*(1 shl it)+step }
                7 -> series("相邻两数之差依次增加 $step") { start + it*(it+1)*step/2 }
                8 -> ask(8, "袋中 $start 红球、$step 蓝球，至少摸出几球一定有红球？不放回。",step+1,5, bounds = 1..maxOf(4, start + step))
            }
        }
    }
}
