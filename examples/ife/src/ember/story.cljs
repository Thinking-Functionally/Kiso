(ns ember.story)

(def dirs
  {:north [0 -1 0] :south [0 1 0] :east [1 0 0] :west [-1 0 0]
   :up [0 0 1] :down [0 0 -1]})

(def messages
  {:help "指令：look / n s e w u d / take X / i / light fire …　另外：clue、undo、save"
   :save-loaded "（已載入上次進度。）"
   :save-done "（已存檔。）"
   :clue-empty "呢度冇乜特別。"
   :resource-gathered "你執到 {amount} {resource}。"
   :undo-empty "冇得再退喇。"
   :undo-done "（時間倒流咗一步。）"
   :dark-warning "一片漆黑。黑暗入面有嘢郁。"
   :item-present "呢度有{item}。"
   :where "去邊？"
   :no-exit "嗰邊冇路。"
   :item-missing "你睇唔到呢樣嘢。"
   :too-dark "太黑喇，乜都摸唔到。"
   :item-not-here "呢度冇。"
   :item-taken "你攞咗{item}。"
   :item-dropped "放低咗。"
   :item-not-carried "你冇呢樣嘢。"
   :inventory-empty "你兩手空空。"
   :inventory-title "你帶住："
   :inventory-item "・{item}"
   :cooling "仲未得，等陣先。"
   :action-failed "唔得。"
   :unknown-command "我唔明你講乜。"
   :no-effect "你試咗，但係乜都冇發生。"})

(def ui
  {:scene-label "場景"
   :stores-title "倉存"
   :carry-title "隨身"
   :map-title "◆ 地圖"
   :exits-title "出口"
   :map-hint "探索外面以繪製地圖。"
   :clue-label "提示"
   :restart-label "重來"
   :mute-label "♪ 聲音"
   :advanced-title "⌨ 打字指令"
   :input-placeholder "例如：take rope，按 Enter"
   :take-label "攞{item}"
   :fire-label "火"
   :fire-labels ["熄滅" "微弱" "燃燒" "旺盛" "熊熊"]
   :direction-labels {:north "北" :south "南" :east "東" :west "西"
                      :up "上" :down "落"}})

(def rooms
  {:dark-room
   {:name [[[:fire>= 2] "火光小屋"] [[:always] "暗房"]]
    :scene :hut :region :indoor
    :desc [[[:fire= 0] "黑。凍。你摸到身邊有一條柴。"]
           [[:fire>= 1] "火光喺木牆上跳動。房間好細，但係暖。"]
           [[:and [:flag :stranger] [:not [:flag :stranger-awake]]]
            "陌生人縮喺角落，一動不動。"]
           [[:and [:flag :stranger-awake] [:not [:flag :builder]]]
            "陌生人喺度震，口唇發紫。"]
           [[:and [:flag :builder] [:not [:flag :ended]]]
            "陌生人坐喺火邊，手指好靈活咁削緊木。"]
           [[:and [:has :coin] [:flag :stranger] [:not [:flag :ended]]]
            "佢盯住你個口袋，一句說話都冇講。"]
           [[:flag :coin-given] "陌生人握住枚銀幣，好似握住一段好遠嘅記憶。"]
           [[:flag :coin-burned] "火入面有一點銀光，慢慢融咗。"]]
    :exits {:east :clearing}
    :guards {:east {:if [:fire>= 1] :else "太黑喇，摸唔到門喺邊。" :hide true}}
    :clue [[[:fire= 0] "凍同黑其實係同一個問題。你手上有條柴。"]
           [[:and [:has :coin] [:flag :stranger]] "佢一直等緊呢樣嘢。交唔交畀佢，由你決定。"]
           [[:and [:flag :builder] [:not [:has :torch]]] "陌生人可以幫你整火把。井底好黑。"]
           [[:not [:flag :stranger]] "火光越旺，越多嘢會搵到嚟。添柴。"]
           [[:always] "火唔會自己食飽。門外有樹林。"]]}
   :clearing
   {:name "空地" :scene :clearing :region :forest
    :desc [[[:always] "樹林圍住一片空地。風好大，地上有好多枯枝。"]]
    :exits {:west :dark-room :north :old-well :east :forest-path}
    :clue [[[:always] "跌咗落地嘅枝，冇人會介意。"]]}
   :forest-path
   {:name "林間小徑" :scene :path :region :forest
    :desc [[[:always] "小徑消失喺霧入面。有棵樹上面掛住啲嘢。"]]
    :exits {:west :clearing}
    :clue [[[:always] "有人喺度留低過嘢。佢應該唔會返嚟攞。"]]}
   :old-well
   {:name "古井" :scene :well :region :forest
    :desc [[[:not [:flag :rope-tied]] "一口乾咗嘅井。井底好似有嘢反光。"]
           [[:flag :rope-tied] "條繩綁實喺井邊，垂落去一片黑暗。"]]
    :exits {:south :clearing :down :well-bottom}
    :guards {:down {:if [:flag :rope-tied] :else "跳落去？你未至於咁絕望。"}}
    :clue [[[:not [:flag :rope-tied]] "落去容易，上返嚟難。你要一樣長嘅嘢。"]
           [[:not [:has :torch]] "下面好黑。陌生人講過，有火把就落得去。"]
           [[:always] "落去啦。"]]}
   :well-bottom
   {:name "井底" :scene :well-bottom :region :cave :dark true
    :desc [[[:always] "濕。靜。有滴水聲。石縫之間有微光。"]]
    :exits {:up :old-well}
    :clue [[[:always] "黑暗入面唔係冇嘢，只係你睇唔到。帶火落嚟。"]]}})

(def actions
  [{:id :light-fire :verb :light :noun :fire :room :dark-room :button "生火" :cost "1 柴"
    :show [:fire= 0]
    :if [:res>= :wood 1] :else "冇柴。出去執啲啦。"
    :do [[:res :wood -1] [:fire 2]
         [:say "火著咗。暖意慢慢爬返上嚟。"]
         [:say "柴燒得好快。門外應該仲有。"]
         [:emit :fire-lit] [:unlock :resources]]}
   {:id :stoke :verb :stoke :noun :fire :room :dark-room :button "添柴" :cost "1 柴" :cooldown 5
    :show [:fire>= 1]
    :if [:res>= :wood 1] :else "冇柴添喇。出去執啲啦。"
    :do [[:res :wood -1] [:fire 1] [:say "火燒得旺啲。"]]}
   {:id :gather :verb :gather :noun :wood :room :clearing :button "執柴" :cooldown 10
    :do [[:res-rand :wood 1 3] [:emit :gathered]]}
   {:id :make-torch :verb :make :noun :torch :room :dark-room :button "整火把" :cost "2 柴"
    :show [:and [:flag :builder] [:not [:has :torch]]]
    :if [:res>= :wood 2] :else "陌生人話：「要兩條柴。」"
    :do [[:res :wood -2] [:give :torch]
         [:say "陌生人將柴頭紮好，喺火度點著，遞咗支火把畀你。"]]}
   {:id :tie-rope :verb :tie :noun :rope :room :old-well :button "綁繩"
    :show [:and [:has :rope] [:not [:flag :rope-tied]]]
    :if [:has :rope] :else "你冇繩。"
    :do [[:move-item :rope :old-well] [:set :rope-tied true]
         [:say "你將繩綁實喺井邊。"]
         [:emit :rope-tied] [:unlock :map]]}
   {:id :give-coin :verb :give :noun :coin :room :dark-room :button "將銀幣交畀陌生人"
    :show [:and [:has :coin] [:flag :stranger] [:not [:flag :ended]]]
    :do [[:move-item :coin nil] [:set :coin-given true] [:set :ended true]
         [:say "陌生人接過銀幣，手震咗一下。「我以為我永遠都搵唔返。」"]
         [:say "佢講起井底，講起一個再冇返嚟嘅人。你第一次聽到佢個名。"]
         [:say "—— 第一章 完 ——"] [:emit :ending]]}
   {:id :burn-coin :verb :burn :noun :coin :room :dark-room :button "將銀幣掟入火"
    :show [:and [:has :coin] [:flag :stranger] [:fire>= 1] [:not [:flag :ended]]]
    :do [[:move-item :coin nil] [:set :coin-burned true] [:set :ended true]
         [:say "銀幣跌入火堆。陌生人跳起身，又慢慢坐返低。"]
         [:say "「都好。」佢話。之後成晚，佢都冇再望過你。"]
         [:say "—— 第一章 完 ——"] [:emit :ending]]}])

(def ticks
  [{:every 30 :if [:fire>= 1]
    :do [[:fire -1] [:when [:fire= 0] [:say "火熄咗。寒氣由門縫滲返入嚟。"]]]}
   {:every 12 :if [:and [:flag :stranger-awake] [:not [:flag :builder]] [:fire>= 1]]
    :do [[:set :builder true]
         [:say "陌生人企起身。佢話佢識整嘢，可以幫你睇住個火。"]
         [:say "佢望一望門外：「有火把，就落得去黑暗嘅地方。」"]
         [:emit :builder]]}
   {:every 10 :if [:and [:flag :stranger] [:not [:flag :stranger-awake]]]
    :do [[:set :stranger-awake true]
         [:say "陌生人喺角落開始震。佢喃喃自語，聽唔清講乜。"]]}
   {:every 20 :if [:and [:flag :builder] [:not [:fire>= 2]] [:res>= :wood 1]]
    :do [[:res :wood -1] [:fire 1] [:say "陌生人添咗條柴。"]]}])

(def triggers
  [{:id :stranger :once true
    :if [:and [:fire>= 3] [:in :dark-room]]
    :do [[:say "門外有腳步聲。一個衣衫襤褸嘅陌生人跌跌撞撞咁入嚟，喺角落倒低。"]
         [:set :stranger true] [:emit :stranger]]}
   {:id :coin-mark :once true
    :if [:has :coin]
    :do [[:say "銀幣背面刻住一個記號。你見過呢個記號——喺陌生人手腕上。"]]}])

(def story
  {:title "暗火"
   :intro ["房間凍到入骨。" "火熄咗。"]
   :dirs dirs
   :save-prefix "ife/ember/v2/"
   :start :dark-room
   :start-state {:resources {:wood 1} :fire 0}
   :resource-names {:wood "柴"}
   :messages messages
   :audio {:default {:freq 55 :cut 300}
           :indoor {:freq 55 :cut 300}
           :forest {:freq 73.4 :cut 900}
           :cave {:freq 41.2 :cut 180}}
   :ui ui
   :rooms rooms
   :items {:rope {:name "一條舊繩" :at :forest-path :sprite :rope}
           :torch {:name "火把" :at nil :light true}
           :coin {:name "舊銀幣" :at :well-bottom :sprite :coin}}
   :actions actions
   :ticks ticks
   :triggers triggers
   :verbs {"look" :look "l" :look "睇" :look
           "go" :go "行" :go
           "take" :take "get" :take "攞" :take "執" :take
           "drop" :drop "放低" :drop
           "i" :inventory "inv" :inventory "inventory" :inventory "背包" :inventory
           "light" :light "點" :light
           "stoke" :stoke "添" :stoke
           "gather" :gather
           "make" :make "整" :make
           "tie" :tie "綁" :tie
           "give" :give "交" :give
           "burn" :burn "掟" :burn}
   :directions {"n" :north "north" :north "北" :north
                "s" :south "south" :south "南" :south
                "e" :east "east" :east "東" :east
                "w" :west "west" :west "西" :west
                "u" :up "up" :up "上" :up
                "d" :down "down" :down "落" :down}
   :nouns {"fire" :fire "火" :fire "wood" :wood "柴" :wood
           "rope" :rope "繩" :rope "torch" :torch "火把" :torch
           "coin" :coin "銀幣" :coin}
   :phrases {"生火" {:verb :light :noun :fire}
             "添柴" {:verb :stoke :noun :fire}
             "執柴" {:verb :gather :noun :wood}
             "整火把" {:verb :make :noun :torch}}})
