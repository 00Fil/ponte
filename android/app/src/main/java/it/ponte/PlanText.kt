package it.ponte

/**
 * Il piano della nutrizionista com'è scritto nel PDF (F.C. body recomp 2026), riga per riga, più la preparazione dei piatti.
 * Indici: [pasto][giorno], pasti colazione, spuntino, pranzo, merenda, cena, pre nanna; giorni da lunedì (giorno 1) a domenica.
 */
object PlanText {
    val MEAL = listOf("Colazione", "Spuntino", "Pranzo", "Merenda", "Cena", "Pre nanna")
    val WATER = listOf(200, 200, 400, 200, 400, 0)

    private val yogurt = listOf("-200g yogurt bianco magro", "-1 cucch. miele", "-1 cucch. proteine in polvere (20g)", "-30g cornflakes senza zuccheri aggiunti")
    private val frittata = listOf("-verdure a piacere es zucchine, spinaci, cipolle", "-2 uova a persona", "-300g patate", "-1 cucch. olio evo", "-spolverata di grana", "-spezie a piacere")
    private val yogIntero = listOf("-125g yogurt intero", "-10g miele (1 cucch.)")
    private val dessert = listOf("1 dessert proteico (150-200g)")

    val TEXT: List<List<List<String>>> = listOf(
        listOf(
            yogurt,
            listOf("-20g proteine in polvere + latte scremato (o nel latte con caffè es x fare cappuccino proteico)", "-50g pane integrale", "-marmellata qb"),
            listOf("-80g pane proteico/segale", "-50g fiocchi latte light", "-10g miele", "-20g noci non salate"),
            listOf(
                "french toast:", "-2 uova sbattute nel piatto", "-2 fette pancarrè da immergere nelle uova sbattute", "-in microonde 2-3 min",
                "-aggiungi come topping sciroppo d'acero zero (marca prozis) e facoltativo zucchero a velo",
            ),
            listOf("-80g pane proteico/di segale", "-50g ricotta light", "-1 cucch.ino marmellata"),
            listOf("Colazione libera"),
            yogurt,
        ),
        listOf(
            listOf("200g frutta fresca (es mirtilli, fragole)", "-20g frutta secca non salata (es mandorle)"),
            listOf("200g frutta fresca (es 1 banana)", "-20g frutta secca non salata (es noci)"),
            listOf("200g frutta fresca (es 1 mela)", "-1 pacchetto carotine baby"),
            listOf("200g frutta fresca (es 3 mandarini)", "-20g frutta secca non salata (es mandorle)"),
            listOf("200g frutta fresca (es 1-2 pere)", "-20g frutta secca non salata (es nocciole)"),
            listOf("200g frutta fresca (es banana)", "-1 pacchetto carotine baby"),
            listOf("200g frutta fresca (es mela)", "-1 pacchetto carotine baby"),
        ),
        listOf(
            listOf("Pokè:", "-cavolo viola, carote, pomodorini", "-riso o quinoa", "-pollo o soia edamame", "-1/4 avocado + olio evo"),
            listOf("frittata di verdure (avanzata):") + frittata,
            listOf("-200g verdure (es zucchine)", "-150g legumi in scatola cotti (es piselli)", "-80g riso (avanzato)", "-20g grana", "-spezie a piacere"),
            listOf("-200g verdure (es finocchi + capperi e olive e insalata)", "-100g pane integrale", "-100g burger (anche veg ok)", "-35g hummus di ceci"),
            listOf("-200g verdure a piacere (80g se verdura in foglia es insalata)", "-70g gallette di patate o mais", "-150g fesa di tacchino (affettato ok)", "-1 cucch. olio evo"),
            listOf("Secondo piatto (usare meno carboidrato)", "-min 250g verdure a piacere (es funghi o passata di pomodoro)", "-100g lonza", "-farina q.b. per fare scaloppine", "-1 cucch. olio evo"),
            listOf(
                "-min 250g verdure a piacere", "-200g purè cotto (ok anche quello in fiocchi, con latte scremato)",
                "-180g pesce bianco filetto (ok anche impanato fatto al forno es bastoncini findus)", "-grana/1 cucch. olio evo",
            ),
        ),
        listOf(
            listOf("-200g frutta fresca", "-10g frutta secca (es noci)"),
            listOf("-200g frutta fresca (es 1-2 pere)", "-20g grana padano"),
            listOf("-200g frutta fresca (es 1 arancia)", "-20g cioccolato"),
            listOf("200g frutta fresca (es 1 banana)", "-1 pacchetto crackers"),
            listOf("-200g frutta fresca (es 3 mandarini)", "-10g frutta secca (es noci)"),
            listOf("-200g frutta fresca"),
            listOf("-200g frutta fresca (es 1 banana)", "-10g frutta secca (es mandorle)"),
        ),
        listOf(
            listOf("frittata di verdure (cucina il doppio):") + frittata,
            listOf("-200g zucchine (cucina il doppio)", "-80g riso (cucina il doppio)", "-100g macinato magro (es di pollo)", "-1 cucch. olio evo"),
            listOf("-passata pomodoro + abbondante soffritto e verdure", "-80g pasta integrale", "-80-100g mozzarella magra/light (con <6g grassi)", "-grana/1 cucch. olio evo"),
            listOf("-min 200g verdure a piacere (es zucchine, peperoni, pomodori ok anche mix surgelati)", "-80g farro o cous cous", "-200g legumi cotti (es piselli)", "-20g grana"),
            listOf("-mix verdure a scelta", "-100g gamberetti surgelati +100g edamame", "-80g riso", "-spezie es zafferano + prezzemolo", "-1 cucch. olio evo o latte di cocco"),
            listOf("Cena libera (es pizza, sushi, piadina)"),
            listOf(
                "Passata di legumi e verdura:", "-verdure a piacere (es carote, zucca, bieta, erbette etc)", "-200g legumi cotti (es ceci in scatola sciacquati bene)",
                "Frullare tutto +", "-100g crostini di pane fatti in casa tostati", "-spolverata di grana",
            ),
        ),
        listOf(yogIntero, dessert, yogIntero, dessert, yogIntero, listOf("/"), listOf("/")),
    )

    val PREP: List<List<List<String>>> = listOf(
        listOf(
            emptyList(),
            listOf("Sciogli le proteine nel latte freddo con lo shaker o un frullino, poi aggiungi il caffè per il cappuccino.", "Tosta il pane e spalma la marmellata."),
            listOf("Tosta il pane, spalma i fiocchi di latte e completa con miele e noci."),
            listOf("Sbatti le uova in un piatto fondo, immergi le fette su entrambi i lati.", "Microonde 2-3 min nello stesso piatto, poi sciroppo e zucchero a velo."),
            listOf("Tosta il pane e spalma ricotta e marmellata."),
            emptyList(),
            emptyList(),
        ),
        List(7) { emptyList() },
        listOf(
            listOf(
                "Cuoci riso o quinoa, anche la sera prima.", "Pollo a cubetti in padella antiaderente con spezie, oppure edamame scongelati in acqua bollente 3-4 min.",
                "Cavolo viola a striscioline, carote a julienne, pomodorini a metà.", "Componi la ciotola e condisci a crudo con avocado e olio.",
            ),
            listOf("È la frittata cucinata ieri sera: 1-2 min in microonde oppure fredda."),
            listOf("Scalda riso e zucchine avanzati, aggiungi i piselli scolati e sciacquati.", "Completa con grana e spezie."),
            listOf("Burger in padella antiaderente o piastra, 3-4 min per lato.", "Insalata di finocchi con capperi e olive.", "Pane farcito con burger e hummus."),
            listOf("Verdure crude o grigliate condite con l'olio.", "Accompagna con fesa e gallette."),
            listOf(
                "Batti le fette di lonza sottili e passale nella farina.", "Padella con l'olio, 2 min per lato, sfuma con un goccio d'acqua o limone.",
                "Funghi trifolati in padella, oppure passata come sugo delle scaloppine.",
            ),
            listOf("Pesce in forno a 200° per 12-15 min (bastoncini 15-18 min).", "Purè con latte scremato.", "Verdure al vapore o in padella."),
        ),
        List(7) { emptyList() },
        listOf(
            listOf(
                "Patate a fette sottili o cubetti: 8-10 min in microonde o in padella con l'olio.", "Aggiungi le verdure tagliate e falle appassire 5 min.",
                "Sbatti le uova con grana e spezie, versa sulle verdure, coperchio e fuoco basso 8-10 min, poi gira (oppure forno a 180° per 20 min).",
                "Metà va nel contenitore per il pranzo di domani.",
            ),
            listOf(
                "Cuoci 160 g di riso e 400 g di zucchine: metà è per il pranzo di domani.", "Zucchine a rondelle in padella; a parte rosola il macinato con le spezie.",
                "Unisci tutto e condisci con l'olio a crudo.",
            ),
            listOf(
                "Soffritto di cipolla, carota e sedano, poi le verdure a pezzetti e la passata: 15 min.", "Cuoci la pasta e condiscila con il sugo.",
                "Mozzarella a dadini a fuoco spento.",
            ),
            listOf("Farro 25-30 min in acqua salata, oppure cous cous in acqua bollente 1:1 coperto 5 min.", "Verdure saltate in padella con i legumi, poi unisci al cereale e completa con grana."),
            listOf(
                "Riso cotto con lo zafferano.", "Verdure in padella, poi gamberetti ed edamame ancora surgelati per 5-6 min.",
                "Unisci il riso e completa con prezzemolo e olio o latte di cocco.",
            ),
            emptyList(),
            listOf(
                "Verdure a pezzi in acqua o brodo vegetale 20-25 min.", "Aggiungi i legumi sciacquati e frulla tutto.",
                "Pane a cubetti tostato in forno o in padella, sopra con il grana.",
            ),
        ),
        List(7) { emptyList() },
    )

    val ANYTIME = listOf("Quando vuoi nella giornata solo se avverti tanta fame", "1 shaker proteico (20g proteine) + acqua")

    /** La guida della nutrizionista, per sezioni. */
    val GUIDE: List<Pair<String, List<String>>> = listOf(
        "Sonno" to listOf(
            "I muscoli non crescono durante l'allenamento, ma mentre dormi, grazie al massimo rilascio dell'ormone della crescita (GH). Dormire poche ore a notte riduce del 15-20% la capacità di sintetizzare nuovo tessuto muscolare e aumenta l'ormone dello stress (cortisolo), che porta all'accumulo di grasso viscerale.",
            "Cerca di tenere una routine quotidiana piuttosto costante (sia l'orario in cui ti corichi che anche quello di risveglio). Sarà importante non stare davanti agli schermi né quando ci si corica, né tantomeno al risveglio per favorire il ritmo circadiano.",
        ),
        "Idratazione" to listOf(
            "I muscoli sono composti per oltre il 70% da acqua. Bere poco penalizza la forza sui massimali, rallenta il metabolismo e causa stitichezza.",
            "Sarà quindi utile associare l'assunzione di acqua a momenti specifici della giornata (es 1 bicchiere appena sveglio, uno allo spuntino, 2-3 a pranzo e così via); cercare di assumere una buona quantità di acqua già al mattino se si sa che nella giornata ti dimentichi; portare una borraccia in università/in palestra; tenere la borraccia a portata di mano; al bar se si beve il caffè, chiedere sempre il bicchiere o la bottiglietta di acqua; nel periodo freddo, assumere l'acqua anche sotto forma di thè/tisane non dolcificate.",
        ),
        "Allenamento" to listOf(
            "Per stimolare la crescita muscolare, sarà fondamentale tenere traccia dei carichi in palestra e cercare di aumentarli di volta in volta (anche se di poco). Sarà altrettanto utile sfruttare qualsiasi finestra di movimento anche se non in maniera continuativa: es parcheggiare lontano (anche solo 5 min più sono già 10 min in più al giorno tra andata e ritorno), fare proprio una camminata apposta di 10-15 min, oppure prendere le scale ogni volta che si ha l'occasione, ecc.",
        ),
        "Il piatto bilanciato" to listOf(
            "È molto importante che ogni pasto sia bilanciato in termini di macro e micronutrienti, contenere quindi un giusto apporto di:",
            "Carboidrati (1/4 di piatto): fonte primaria di energia per il corpo e il cervello. Meglio se integrali e non raffinati.",
            "Proteine (1/4 di piatto): fondamentali per il mantenimento della massa muscolare e il sistema immunitario.",
            "Lipidi (1 cucchiaio): importanti per il corretto funzionamento ormonale e la salute cellulare.",
            "Fibre (1/2 piatto verdura): verdure ai pasti principali e frutta agli spuntini. Le verdure rappresentano la base di ogni pasto principale. Si raccomanda di consumarne almeno 2 porzioni al giorno, una a pranzo e una a cena. Non devono essere considerate un semplice contorno, ma la parte principale del piatto, attorno alla quale si costruisce il resto del pasto.",
            "Acqua (2 bicchieri colmi): naturale o frizzante; sotto forma di thè/tisana non dolcificata (es tisane a freddo marca l'Angelica), ok anche occasionalmente la bibita zero.",
            "Spezie e aromi: puoi usare senza problemi tutte le spezie, condimenti quali aceto, limone, salsa di pomodoro, salse zero (es ketchup heinz). Attenzione invece alle glasse e all'eccesso di sale.",
        ),
        "Evitare nel quotidiano" to listOf(
            "Alcol, cibi fritti, snack come patatine, gelati confezionati, salse (maionese, glasse), panna, dolciumi confezionati (muffin, plumcake, brioches, etc), succhi di frutta (anche con dicitura zero zuccheri aggiunti/da agricoltura bio/100%frutta→scegliere piuttosto spremuta, estratti, frullati di frutta o bibite zero kcal)",
        ),
        "Limitare nel quotidiano" to listOf("zucchero, caramelle e dolciumi, bibite zuccherate, insaccati, sale."),
        "Nota bene" to listOf(
            "Occasionalmente si possono consumare (es la brioche e il succo a colazione il sabato mattina o la domenica) nell'ottica di un piano alimentare realistico che includa anche gli eventi e la socialità, ma non nel quotidiano.",
        ),
        "Note al piano" to listOf(
            "-il peso indicato è in riferimento al peso a crudo, al netto degli scarti (eccetto quando indicato a cotto es. purè cotto, legumi in scatola).",
            "-le verdure si può anche evitare di pesarle, ma la porzione indicata è minimo 200g (se in foglia 80g)",
            "-10g di olio evo corrispondono a un cucchiaio da minestra",
            "-per condire si possono utilizzare salsa di pomodoro, salsa di soia, spezie ed erbe aromatiche (origano, basilico, rosmarino, curcuma, pepe, aglio) e succo di limone o aceto di mele.",
            "-attenzione alla DIFFERENZA TRA FRUTTA SECCA (a guscio o semi oleaginosi) e frutta essiccata (o disidratata):",
            "Frutta secca (a guscio / semi oleosi): include noci, mandorle, nocciole, pistacchi, anacardi e pinoli. Ha una consistenza croccante, pochi zuccheri e tanti grassi buoni, proteine, fibre e sali minerali",
            "Frutta essiccata o disidratata: è frutta fresca (come fichi, albicocche, prugne, uva passa o mango) a cui viene tolta l'acqua, spesso tramite esposizione al sole o aria calda. Resta più morbida o gommosa, con zuccheri concentrati e calorie più alte rispetto al frutto fresco.",
        ),
    )

    /** Sostituzioni com'è scritto nel PDF, per gruppo. */
    val SUBS: List<Pair<String, List<String>>> = listOf(
        "Verdura (1/2 piatto)" to listOf(
            "Sono da variare il più possibile sia cotte che crude, vanno bene anche quelle surgelate e anche i passati/minestroni (attenzione se confezionati o già pronti che non contengano le patate, o che ce ne sia una quantità minima).",
        ),
        "Carboidrati (1/4 piatto)" to listOf(
            "-300g patate", "-80g pasta di semola (integrale o normale)", "-80g riso", "-80g farro", "-80g quinoa", "-80g cous cous", "-200g gnocchi",
            "-100g pane (integrale o proteico)", "-40-50g farina", "-200g purè cotto", "-200g polenta cotta", "-n.6-7 wasa proteici o integrali",
            "Occasionalmente:", "-1 pacchetto cracker integrali",
        ),
        "Proteine (1/4 piatto)" to listOf(
            "-50g legumi secchi (fagioli, lenticchie, piselli, fagiolini, ceci, edamame, lupini)", "-200g legumi cotti/in scatola", "-150g pollo", "-150g tacchino",
            "-100g lonza", "-2 uova di gallina", "-350 albume (pastorizzato es quello in brick)", "-180g filetto pesce magro", "-100g tartare di salmone o tonno",
            "-100g salmone cotto o affumicato", "-100g macinato magro", "-200g crostacei", "-100g tofu",
            "-80-100g formaggio magro/light (<6g grassi su 100g) es feta light, mozzarella light, ricotta light, fiocchi di latte light.",
            "Occasionalmente:", "-80g tonno al naturale in scatola", "-1 scatoletta tonno sotto'olio sgocciolato", "-100-120g bistecca di manzo/roast beef",
            "-50g formaggio molle non magro", "-100g burger (anche se vegetale)",
            "Meno possibile:", "-60-80g affettato sgrassato (es bresaola, pollo, tacchino, prosciutto sgrassato)",
        ),
        "Grassi (1 cucchiaio)" to listOf(
            "-10g olio evo", "-20g grana o formaggio stagionato non magro", "-10g frutta secca non salata (es mandorle, noci, arachidi o burro 100% frutta secca)",
            "-25g pesto di basilico o sughi pronti", "-10g semi (es semi di lino, chia, sesamo)", "-40g avocado (1/4)", "-35g hummus di ceci",
        ),
        "Facoltativo" to listOf(
            "-limone", "-salsa pomodoro", "-salsa soia iposodica", "-aceto (anche balsamico)", "-spezie", "-sale (iposodico, iodato)", "-salse \"zero\" es marca prozis",
        ),
    )
}
