# HealthForge

Zdraví a digitální rovnováha pro Android 8 a novější, 26 widgetů a propojení s Health Connect. Vzhled a motivy jako [NewsForge](https://github.com/krovak1/newsforge). Aplikace nemá povolení k internetu, údaje zůstávají v telefonu.

![Obrazovky](docs/obrazovky.png)

- **Domů:** kruhy dne (kroky, svižný pohyb, aktivní hodiny), tep, spánek, voda, displej, kyslík, váha, návyky a nejlepší výkony za měsíc.
- **Zdraví:** tep, spánek s fázemi, kyslík, kroky, voda, váha a BMI, tlak, variabilita tepu. Vodu, váhu, tlak a tep zapíšete ručně.
- **Digitální rovnováha:** čas u displeje, odemčení, aplikace, denní limity, soustředění, večerka s režimem Nerušit, přestávky a klidný dech.
- **Cvičení:** deset druhů, venku trasa z GPS, tempo, převýšení a hlášení kilometrů hlasem.

## Uspořádání karet

Na obrazovkách **Domů**, **Zdraví** a **Digitální rovnováha** klepněte nahoře na ikonu posuvníků. Zaškrtnutím vyberete karty, šipkami upravíte jejich pořadí. Každá obrazovka má vlastní nastavení a možnost obnovit výchozí rozložení.

## Widgety

![Widgety](docs/widgety-tmavy.png)
![Jako aplikace, motiv Mušle](docs/widgety-motiv.png)

Pět podkladů, nastavitelné krytí, všechny jdou roztáhnout. Voda má tlačítko na přidání sklenice, Soustředění na zapnutí. Údaje na obrázcích jsou smyšlené.

V aplikaci otevřete **Widgety → Na ploše → Upravit** nebo podržte widget na ploše a zvolte úpravy. V části **Zobrazené údaje** vyberte obsah a klepněte na **Uložit**. Každá kopie má vlastní nastavení. Tlačítko **Obnovit výchozí údaje** ponechá podklad a krytí beze změny.

U řádků a dlaždic vybíráte jednotlivá pole, u kruhů cíle od vnějšího po vnitřní. U specializovaných widgetů můžete například zvolit týdenní maximum místo průměru nebo zbývající množství vody místo cíle. Dostupnost údajů závisí na měření a oprávněních.

Ve widgetech **Zdraví řádek**, **Displej řádek**, **Kroky po hodinách** a **Displej po hodinách** můžete v nabídce **Denní cíle** zapnout tři kruhy. Pro každý kruh vyberte jiný cíl z kroků, pohybu, aktivních hodin, vody a spánku. U velmi nízkého grafu widget zvětšete na výšku, aby se kruhy vešly.

## Odkud jsou údaje

- **Health Connect** čte, co do něj zapisují hodinky a ostatní aplikace, a dostává zpátky vodu, váhu, tlak, tep a cvičení z HealthForge.
- **Čidlo telefonu** počítá kroky i bez hodinek. Když je mají oba, platí vyšší číslo, nikdy součet.
- **Bez hodinek** se spánek odhadne podle zhasnutého displeje a je označený jako odhad.

## Běh na pozadí

1. Služba s trvalým oznámením obnoví widgety při rozsvícení displeje a pak každé 3 minuty. Jde vypnout.
2. Widgety si samy drží budík zhruba po 10 minutách. Telefon kvůli němu nevstává, dožene ho při probuzení.
3. WorkManager obnovuje každých 15 minut a systém budí widgety každých 30 minut.

Po restartu telefonu a po aktualizaci se všechno spustí samo. V aplikaci povolte běh bez omezení baterie a v Health Connect přístup na pozadí.

## Sestavení

`scripts/build-apk.sh release` nebo `scripts\build-apk.bat release`. Testy: `./gradlew testDebugUnitTest`, obrázky uloží `-Pobrazky=/cesta`. Po přidání widgetu do `Draw.KINDS` spusťte `scripts/generuj.py`.

**Podpisový klíč** leží ve složce `klic` vedle projektu, nikdy v repozitáři. Bez něj Android nedovolí aktualizaci. `vse.sh` (`vse.bat`) ho uloží do tajných proměnných repozitáře, nahraje změny a vydá novou verzi.

Ikony [Material Icons](https://fonts.google.com/icons) (Apache 2.0). Údaje jsou orientační, aplikace není zdravotnický prostředek. Licence GPL-3.0. Marek Chromý.
