package app.orchard.tv.ui.home

internal object QuizLanguages {
    private val stages = QuizOptions.stages.map { it.first }

    // Four related words per line. Every spelling question includes the meaning.
    private val vocabulary = listOf(
        """
        apple=苹果 pear=梨 banana=香蕉 peach=桃子
        dog=狗 cat=猫 duck=鸭子 rabbit=兔子
        pen=钢笔 pencil=铅笔 ruler=尺子 eraser=橡皮
        red=红色 blue=蓝色 yellow=黄色 green=绿色
        hand=手 ear=耳朵 head=头 nose=鼻子
        chair=椅子 desk=课桌 door=门 window=窗户
        milk=牛奶 rice=米饭 bread=面包 egg=鸡蛋
        one=一 two=二 three=三 four=四
        """,
        """
        winter=冬季 summer=夏季 spring=春季 autumn=秋季
        sunny=晴朗的 windy=多风的 cloudy=多云的 rainy=多雨的
        always=总是 sometimes=有时 never=从不 often=经常
        hospital=医院 library=图书馆 museum=博物馆 bookstore=书店
        breakfast=早餐 lunch=午餐 dinner=晚餐 snack=零食
        bike=自行车 train=火车 ship=轮船 plane=飞机
        teacher=教师 nurse=护士 driver=司机 farmer=农民
        dance=跳舞 sing=唱歌 swim=游泳 draw=画画
        """,
        """
        cousin=堂表兄弟姐妹 uncle=叔叔 aunt=阿姨 brother=兄弟
        favorite=最喜爱的 healthy=健康的 hungry=饥饿的 tired=疲倦的
        geography=地理 history=历史 biology=生物学 physics=物理学
        village=村庄 town=城镇 capital=首都 country=国家
        collect=收集 borrow=借入 lend=借出 return=归还
        umbrella=雨伞 jacket=夹克衫 skirt=裙子 sock=短袜
        arrive=到达 leave=离开 visit=参观 travel=旅行
        between=在两者之间 beside=在旁边 behind=在后面 under=在下面
        """,
        """
        advice=建议 experience=经验 decision=决定（名词） reason=原因
        improve=改善 describe=描述 prepare=准备 invite=邀请
        pollution=污染 forest=森林 environment=环境 planet=行星
        possible=可能的 necessary=必要的 careful=仔细的 serious=严肃的
        silence=沉默 truth=真相 danger=危险 success=成功
        suddenly=突然地 quietly=安静地 slowly=缓慢地 finally=最后
        protect=保护 repair=修理 explain=解释 discuss=讨论
        activity=活动 competition=比赛 journey=旅程 meeting=会议
        """,
        """
        pronunciation=发音（名词） grammar=语法 vocabulary=词汇 conversation=交谈
        manage=管理 require=要求 avoid=避免 support=支持
        confident=自信的 patient=有耐心的 private=私人的 polite=有礼貌的
        influence=影响 advantage=优点 purpose=目的 achievement=成就
        encourage=鼓励 discover=发现 translate=翻译 review=复习
        research=研究 knowledge=知识 method=方法 ability=能力
        chance=机会 choice=选择（名词） challenge=挑战 progress=进步
        local=当地的 ancient=古代的 public=公共的 international=国际的
        """
    )

    fun english(grade: Int) = buildList {
        vocabulary.forEachIndexed { level, sheet ->
            val stage = stages[level + 3]
            if (stage != grade) return@forEachIndexed
            for ((row, line) in sheet.trimIndent().lines().withIndex()) {
                val group = line.split(' ').map { it.substringBefore('=') to it.substringAfter('=') }
                for ((slot, pair) in group.withIndex()) {
                    val (word, meaning) = pair
                    val rest = group.filter { it.first != word }
                    fun wordQuestion(prompt: String, options: List<String>) {
                        add(QuizQuestion(prompt, options, setOf(0), if (level < 2) 2 else 3, stage, QuizOptions.ENGLISH))
                    }
                    wordQuestion("给单词 $word 选出中文意思。", listOf(meaning) + rest.map { it.second })
                    if (slot == row % 4) wordQuestion("哪个单词表示“$meaning”？", listOf(word) + rest.map { it.first })
                    if (slot != (row + 2) % 4) continue
                    val n = word.length / 2
                    val gap = word.replaceRange(n, n + 1, "＿")
                    wordQuestion("拼出“$meaning”：$gap 应填哪个字母？",
                        (word[n] + "aeiostnr").toList().distinct().take(4).map(Char::toString))
                }
            }
        }
    }

    fun poetry(grade: Int) = buildList {
        poems.forEachIndexed { level, sheet ->
            val stage = stages[level]
            if (stage != grade) return@forEachIndexed
            val rows = sheet.trimIndent().lines().map { it.split('|') }
            for ((name, first, last) in rows) {
                fun addLine(prompt: String, answer: String, alternatives: List<String>) {
                    val choices = (listOf(answer) + alternatives).distinct().take(4)
                    add(QuizQuestion(prompt, choices, setOf(0), (1 + level / 3), stage, 3))
                }
                val others = rows.filter { it[0] != name }
                addLine("“$first，$last”出自哪首诗词？", name, others.map { it[0] })
                addLine("接一接《$name》：“$first，……”", last, others.map { it[2] })
                for (line in listOf(first, last)) {
                    val n = if (level <= 2) line.lastIndex else line.length / 2
                    val gap = line.replaceRange(n, n + 1, "□")
                    addLine("《$name》中的“$gap”，方框里填什么？", line[n].toString(),
                        others.map { it[1].last().toString() } + listOf("春", "花", "月", "山"))
                }
            }
        }
    }

    private val poems = listOf(
        """
        咏鹅|白毛浮绿水|红掌拨清波
        静夜思|床前明月光|疑是地上霜
        春晓|春眠不觉晓|处处闻啼鸟
        悯农|锄禾日当午|汗滴禾下土
        画|远看山有色|近听水无声
        江南|江南可采莲|莲叶何田田
        """,
        """
        古朗月行|小时不识月|呼作白玉盘
        登鹳雀楼|白日依山尽|黄河入海流
        夜宿山寺|危楼高百尺|手可摘星辰
        梅花|墙角数枝梅|凌寒独自开
        小池|小荷才露尖尖角|早有蜻蜓立上头
        画|春去花还在|人来鸟不惊
        寻隐者不遇|松下问童子|言师采药去
        风|解落三秋叶|能开二月花
        """,
        """
        赠汪伦|桃花潭水深千尺|不及汪伦送我情
        池上|小娃撑小艇|偷采白莲回
        咏柳|不知细叶谁裁出|二月春风似剪刀
        村居|儿童散学归来早|忙趁东风放纸鸢
        静夜思|举头望明月|低头思故乡
        春晓|夜来风雨声|花落知多少
        望庐山瀑布|飞流直下三千尺|疑是银河落九天
        绝句|两个黄鹂鸣翠柳|一行白鹭上青天
        晓出净慈寺送林子方|接天莲叶无穷碧|映日荷花别样红
        登鹳雀楼|欲穷千里目|更上一层楼
        敕勒歌|天苍苍|野茫茫
        江雪|千山鸟飞绝|万径人踪灭
        """,
        """
        春日（秦观）|一夕轻雷落万丝|霁光浮瓦碧参差
        夜雨寄北|君问归期未有期|巴山夜雨涨秋池
        嫦娥|云母屏风烛影深|长河渐落晓星沉
        商山早行|鸡声茅店月|人迹板桥霜
        钱塘湖春行|几处早莺争暖树|谁家新燕啄春泥
        游山西村|从今若许闲乘月|拄杖无时夜叩门
        西江月·夜行黄沙道中|明月别枝惊鹊|清风半夜鸣蝉
        田园乐|桃红复含宿雨|柳绿更带朝烟
        田园乐|花落家童未扫|莺啼山客犹眠
        田园乐|山下孤烟远村|天边独树高原
        定风波|莫听穿林打叶声|何妨吟啸且徐行
        己亥杂诗|浩荡离愁白日斜|吟鞭东指即天涯
        马诗|大漠沙如雪|燕山月似钩
        白雪歌送武判官归京|忽如一夜春风来|千树万树梨花开
        望岳|会当凌绝顶|一览众山小
        南园十三首|男儿何不带吴钩|收取关山五十州
        长歌行|百川东到海|何时复西归
        赠从弟|亭亭山上松|瑟瑟谷中风
        鹿柴|返景入深林|复照青苔上
        """,
        """
        春望|国破山河在|城春草木深
        十一月四日风雨大作|夜阑卧听风吹雨|铁马冰河入梦来
        观沧海|树木丛生|百草丰茂
        观沧海|东临碣石|以观沧海
        观沧海|水何澹澹|山岛竦峙
        观沧海|秋风萧瑟|洪波涌起
        短歌行|月明星稀|乌鹊南飞
        题西林壁|不识庐山真面目|只缘身在此山中
        秋词|自古逢秋悲寂寥|我言秋日胜春朝
        渔歌子|西塞山前白鹭飞|桃花流水鳜鱼肥
        石灰吟|千锤万凿出深山|烈火焚烧若等闲
        听蜀僧濬弹琴|蜀僧抱绿绮|西下峨眉峰
        书湖阴先生壁|一水护田将绿绕|两山排闼送青来
        秋夜将晓出篱门迎凉有感|三万里河东入海|五千仞岳上摩天
        蜀相|映阶碧草自春色|隔叶黄鹂空好音
        行路难|长风破浪会有时|直挂云帆济沧海
        浣溪沙|无可奈何花落去|似曾相识燕归来
        酬乐天扬州初逢席上见赠|沉舟侧畔千帆过|病树前头万木春
        冬夜读书示子聿|古人学问无遗力|少壮工夫老始成
        望月怀远|情人怨遥夜|竟夕起相思
        """,
        """
        次北固山下|潮平两岸阔|风正一帆悬
        次北固山下|海日生残夜|江春入旧年
        闻王昌龄左迁龙标遥有此寄|杨花落尽子规啼|闻道龙标过五溪
        江南逢李龟年|正是江南好风景|落花时节又逢君
        夜雨寄北|何当共剪西窗烛|却话巴山夜雨时
        潼关|河流大野犹嫌束|山入潼关不解平
        登幽州台歌|前不见古人|后不见来者
        望岳|造化钟神秀|阴阳割昏晓
        登飞来峰|不畏浮云遮望眼|自缘身在最高层
        游山西村|山重水复疑无路|柳暗花明又一村
        己亥杂诗|落红不是无情物|化作春泥更护花
        泊秦淮|商女不知亡国恨|隔江犹唱后庭花
        """,
        """
        野望|树树皆秋色|山山唯落晖
        黄鹤楼|晴川历历汉阳树|芳草萋萋鹦鹉洲
        使至塞上|大漠孤烟直|长河落日圆
        渡荆门送别|山随平野尽|江入大荒流
        钱塘湖春行|乱花渐欲迷人眼|浅草才能没马蹄
        饮酒（其五）|采菊东篱下|悠然见南山
        春望|感时花溅泪|恨别鸟惊心
        雁门太守行|黑云压城城欲摧|甲光向日金鳞开
        赤壁|东风不与周郎便|铜雀春深锁二乔
        送杜少府之任蜀州|海内存知己|天涯若比邻
        题破山寺后禅院|曲径通幽处|禅房花木深
        卜算子·咏梅（陆游）|零落成泥碾作尘|只有香如故
        """,
        """
        行路难（其一）|欲渡黄河冰塞川|将登太行雪满山
        酬乐天扬州初逢席上见赠|今日听君歌一曲|暂凭杯酒长精神
        水调歌头·明月几时有|但愿人长久|千里共婵娟
        月夜忆舍弟|露从今夜白|月是故乡明
        长沙过贾谊宅|秋草独寻人去后|寒林空见日斜时
        无题（李商隐）|春蚕到死丝方尽|蜡炬成灰泪始干
        渔家傲·秋思|浊酒一杯家万里|燕然未勒归无计
        破阵子·为陈同甫赋壮词以寄之|马作的卢飞快|弓如霹雳弦惊
        白雪歌送武判官归京|山回路转不见君|雪上空留马行处
        过零丁洋|山河破碎风飘絮|身世浮沉雨打萍
        过零丁洋|人生自古谁无死|留取丹心照汗青
        十五从军征|十五从军征|八十始得归
        """
    )
}
