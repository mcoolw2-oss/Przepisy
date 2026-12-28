# PRZEPISY V9 (1.5)

Aktualizacja V8.1. Zachowano zdjęcie kategorii Śniadania i dotychczasowe funkcje.

Pełny projekt Android Studio (Kotlin, Jetpack Compose), aktualizacja V7.1. Zachowano identyfikator pl.przepisy.app, istniejący format recipes.json, import/eksport .prze v2 i zgodność z plikami V1/V4/V5.

## Zmiany V9
- Pakiet startowy w `app/src/main/assets/starter_recipes.prze` jest bezpośrednio oparty na eksporcie przekazanym przez użytkownika (liczba przepisów: 1). Wczytywany tym samym mechanizmem co import .prze, również dla osadzonych zdjęć. Wczytanie odbywa się jednorazowo po pierwszym uruchomieniu/aktualizacji, jeśli po bezpiecznej migracji zbiór jest pusty. Nie dodaje duplikatów po ponownym uruchomieniu i nie przywraca celowo usuniętych przepisów.
- Usunięto dawny zestaw przykładowy jako domyślną zawartość aplikacji. Przy aktualizacji usuwane są wyłącznie dokładnie pasujące, niezmienione przykłady ze starych wersji (stare wersje nie miały flagi przykładu). Zmienione przepisy, ulubione, zdjęcia, źródła i aktywny lub wstrzymany szkic są chronione. Jeżeli pozostały własne przepisy, pakietu nie dodajemy.
- Ustawienia → Motyw aplikacji → poniżej **Instrukcja obsługi**: pełnoekranowa, przewijana pomoc po polsku, działająca bez internetu. Opisuje przeglądanie, dodawanie, import z URL, szkic i zdjęcia, składniki, kalkulator, kroki, czytanie i minutnik, import, eksport, udostępnianie, kopię zapasową i motyw.

### Testy V9 na urządzeniu
1. Czysta instalacja: pojawia się wyłącznie zawartość przekazanego pliku startowego. Drugie uruchomienie nie dodaje duplikatów. Usuń wszystkie przepisy i uruchom ponownie — lista pozostaje pusta.
2. Aktualizacja z V8.1 z własnymi przepisami i starymi przykładami: niezmienione stare przykłady znikają, własne oraz zmienione/ulubione przykłady pozostają. Jeżeli nie ma innych przepisów, pojawia się pakiet startowy.
3. Aktualizacja z otwartym/wstrzymanym szkicem: oryginał edytowanego przepisu oraz szkic nadal dostępne. Wykonaj Wróć i Odrzuć szkic w kontrolowanym teście.
4. Instrukcja obsługi widoczna poniżej Motyw aplikacji; sprawdź przewijanie, Wróć do ustawień oraz systemowy przycisk Wstecz.
5. Testy jednostkowe StarterPackPolicyTest obejmują identyfikację niezmienionych przykładów, ochronę edycji/ulubionych/zdjęć/szkiców i ponowne uruchomienie ze starterem.

## Zmiany V8.1
- Przywrócono podział każdego akapitu na kroki przy kropkach, znakach zapytania i wykrzyknikach; kolejne wiersze również stanowią nowe kroki. Wcześniejszy algorytm pomijał zdania w wielowierszowych przepisach i zachowywał niepodzielone akapity z importu internetowego.
- Jeden mechanizm obowiązuje przy wczytywaniu zapisanych przepisów, imporcie .prze, pobieraniu z linku i zapisywaniu edycji. Nie trzeba ponownie edytować starych przepisów. Format zapisu pozostaje zgodny z V8. Podział nie usuwa tekstu ani znaków interpunkcyjnych; skróty, liczby dziesiętne i numerację rozpoznaje heurystycznie.
- Pod polem przygotowania w edytorze widać liczbę kroków obliczaną na bieżąco.
- Test rzeczywistej klasy RecipeStepSplitter na JVM: 8 przypadków zakończonych powodzeniem, w tym 4 akapity podzielone na 16 zdań/kroków. Dodano testy JUnit. Pełnej aplikacji Android nie skompilowano w tym środowisku.

## Zmiany V8
- Wybrana ikona systemowa: kolorowa otwarta książka kucharska z bazylią i pomidorem na grafitowym tle. Ikona adaptacyjna Androida oraz zasób PNG.
- Pełnoekranowy edytor (bez automatycznie zamykanego okna dialogowego), dwuwierszowa nazwa przepisu. Szkic lokalnie zapisuje nazwę, składniki, sposób przygotowania, kategorię, link, ustawienie importu zdjęć i ścieżki dodanych zdjęć przy każdej zmianie. Przełączenie aplikacji/obrót ekranu/odtworzenie procesu przywraca aktywny szkic. Wróć zachowuje szkic, Zapisz zapisuje właściwy przepis i usuwa szkic, a Odrzuć szkic wymaga potwierdzenia. Jest jeden szkic naraz; przy próbie drugiej edycji użytkownik wybiera wznowienie lub odrzucenie pierwszej. Szkic nie trafia do listy ani do eksportu przed zapisaniem.
- Wszystkie zdjęcia z galerii, importu .prze i internetu pozostają automatycznie normalizowane do 480 × 360 px / 28 KiB. Przy pierwszym uruchomieniu V8 starsze fotografie w folderze aplikacji są automatycznie zmniejszane w ich istniejącej lokalizacji; nieudany zapis pozostawia oryginał. Operacja jest nieodwracalna w przypadku sukcesu. Usunięto opcję ręcznego zmniejszania zdjęć z menu.
- Eksport z ustawień: osobny wiersz Wszystkie/Wyczyść oraz osobny wybór kategorii. Po zaznaczeniu przepisów i kliknięciu Dalej dostępne są Wyślij plik .prze, Wyślij tekst oraz Zapisz plik .prze (te same opcje co dla pojedynczego przepisu). Wysyłka tekstu zawiera kolejne wybrane przepisy; bardzo duże zaznaczenie wymaga wysyłki jako plik lub zmniejszenia liczby pozycji. Kopia zapasowa nadal zapisuje cały zbiór do pliku.
- Usunięto pływający pomarańczowy przycisk Dodaj przepis. Dolna nawigacja ma etykietę Dodaj przepis.

### Testy V8 na telefonie
1. Otwórz Dodaj przepis, wpisz kilka pól, dodaj zdjęcie, przełącz się do przeglądarki lub wyświetl ją w oknie pływającym, skopiuj tekst i wróć. Formularz ma pozostać otwarty i nie tracić wpisów. Obróć ekran i w opcjach programisty sprawdź odtwarzanie aktywności (Nie zachowuj aktywności). Po powrocie ma pojawić się ten sam szkic.
2. Użyj Wróć, otwórz Dodaj przepis ponownie, sprawdź szkic. Odrzuć szkic dopiero po potwierdzeniu. Zapisz inny szkic i sprawdź, że zapisano tylko jeden przepis. Powtórz edycję zapisanego przepisu oraz usunięcie zdjęcia w szkicu i odrzucenie zmian.
3. Zainstaluj aktualizację nad V7.1 z zachowaniem danych. Sprawdź, czy stare zdjęcia mają 480 × 360 px / 28672 B, a lista przepisów i miniatury nie zniknęły. Przetestuj zdjęcia z galerii, .prze i linku.
4. W Ustawieniach → Eksportuj przepisy: zaznacz kategorię, użyj Wyczyść, zaznacz dwa przepisy, przejdź Dalej. Przetestuj każdą z trzech opcji. Zapisany/wysłany plik zaimportuj i sprawdź oba tytuły i kategorie.
5. Sprawdź ikonę na ekranie głównym telefonu i czy jedyny przycisk dodawania na ekranie głównym znajduje się w dolnym pasku. Testy jednostkowe RecipeDraftTest sprawdzają serializację niepełnego szkicu i stabilny identyfikator.

## Zmiany V7
- Pole Źródło znajduje się jako pierwsze w formularzu dodawania i edycji. Zaznaczona domyślnie opcja **Pobierz także zdjęcia (do 4)** pobiera fotografie wraz z przepisem, również po wybraniu wariantu. Wykrywa obraz z metadanych Recipe, Open Graph i treści artykułu, uwzględnia zdjęcia ładowane leniwie. Filtruje miniatury, reklamy i inne elementy. Obrazy są pobierane z HTTPS, z limitem rozmiaru i liczby prób, a następnie normalizowane do 480 × 360 px / 28 KiB. Można je usunąć koszem przed zapisem lub później w edycji. Niepowodzenie pobrania obrazu nie kasuje treści przepisu. Strony mogą blokować pobieranie zdjęć; zdjęcia różnych wariantów mogą wymagać ręcznej selekcji.
- Czytanie kroków jest **domyślnie włączone** przy zainstalowanym polskim głosie offline. Ustawienie wyciszenia jest zapamiętane. Małe ikonki czytania i minutnika znajdują się przed tekstem kroku, bez karty nakładającej się na tekst. Panel minutnika znika po zmianie kroku, czas odlicza dalej.
- Gest rozciągania/zbliżania dwóch palców na tekście kroku zmienia jego rozmiar (18–56 sp). Rozmiar jest zapamiętywany, a jeden palec nadal służy do przewijania.
- Podpowiedzi składników mają nowy lokalny matcher: odmiany polskich nazw, wybrane synonimy, związki wielowyrazowe, rozróżnianie rodzajów mąki/cukru/czekolady, negacje, oddzielne składniki jajka. Nie dopasowuje już dowolnych krótkich prefiksów. W niejednoznacznych przypadkach rezygnuje z podpowiedzi; nie jest to analiza gwarantująca 100% poprawności. Ilości w chipach pochodzą z listy przepisu, niekoniecznie z danego kroku (np. „połowa masła”).
- Przeliczone składniki są widoczne dopiero po naciśnięciu **Przenieś do przepisu**. **Wyczyść** w kalkulatorze usuwa wyniki i wraca do składników. Nowe/importowane przepisy zaczynają z oryginalnymi ilościami. Starsze zapisane przeliczenia bez nowej flagi zastosowania nie są wyświetlane (można je ponownie obliczyć). Oryginalne składniki nie są zmieniane.
- Ikona udostępniania pokazuje wybór: **Wyślij plik .prze** albo **Wyślij tekst przepisu**, które uruchamiają systemowy wybór aplikacji Android (np. Signal, Messenger, Gmail, jeśli zainstalowane i obsługują dany typ danych). Opcja **Zapisz plik .prze** zachowuje dotychczasowe zapisywanie do folderu. Plik jest udostępniony przez FileProvider z tymczasowym uprawnieniem odczytu, bez dostępu do całej pamięci aplikacji.

### Testy regresji V7 na telefonie
1. Dodaj nowy przepis z URL. Pole linku jest pierwsze, przy zaznaczonej opcji zdjęcia trafiają do miniatur. Usuń jedno, zapisz, sprawdź galerię. Spróbuj także importu bez zaznaczenia opcji zdjęć.
2. Otwórz krok przepisu. Gdy polski głos offline jest dostępny, czytanie powinno zacząć się automatycznie. Wyłącz i ponownie włącz ikoną. Uruchom minutnik, przejdź dalej — panel się chowa, odliczanie nadal działa. Powiększ i zmniejsz tekst dwoma palcami; sprawdź zwykłe przewijanie.
3. Otwórz nowy/importowany przepis. Składniki mają tylko oryginalne ilości. Otwórz kalkulator i zastosuj przeliczenie, sprawdź dodatkowe wartości. Ponownie otwórz kalkulator, wybierz Wyczyść — wraca sama oryginalna lista.
4. Sprawdź podpowiedzi na przykładowych krokach: „utrzyj masło”, „przełóż masę”, „dodaj mąkę ziemniaczaną”, „wymieszaj cukier puder i cukier”, „ubij białka”, „zrób masę bez cukru”.
5. Z ikony udostępniania wybierz plik .prze, wyślij do zainstalowanej aplikacji obsługującej pliki, ponownie zaimportuj otrzymany plik. Sprawdź też wysyłkę tekstu oraz samo zapisywanie pliku.
6. Uruchom `:app:testDebugUnitTest` — dodano przypadki syntetyczne dla identyfikowania składników i obrazów, bez pobierania danych z internetu.

## Nowości
- Ciemny interfejs na podstawie przesłanego wzoru: dwukolumnowe kategorie z lokalnymi ilustracjami, wyszukiwarka, liczniki, dolna nawigacja, przycisk dodawania; ekran przepisu z dużym zdjęciem, miniaturami, odhaczanymi składnikami i przyciskiem rozpoczynania; ekran kroków z paskiem postępu, przyciskami na dole i pełnoekranowe ustawienia.
- Zachowane wszystkie poprzednie kategorie; dodano Śniadania. Kategorie i liczby przepisów nie są wartościami przykładowymi ze wzoru. Źródło jest klikalne. Liczba porcji i czas całego przepisu nie są pokazywane, ponieważ dotychczasowe dane ich nie przechowują.
- Minutnik: Start/Stop, dźwięk mechanicznego dzwonka. Przejście do kolejnego lub poprzedniego kroku zamyka panel, nie zatrzymując odliczania. Ikona i pozostały czas są nadal widoczne.
- W krokach karta sugerowanych składników na podstawie słów występujących w bieżącym kroku (heurystyka, nie gwarantuje pełnej listy). Czytanie kroków startuje domyślnie, jeśli urządzenie ma lokalny polski głos TTS; nie są to polecenia głosowe.
- Import .prze pokazuje przewijaną listę faktycznie zapisanych nazw (łącznie z dopiskiem „nowy”) i kategorii.
- Zdjęcia dodawane z galerii i odczytywane z .prze są konwertowane na JPEG 480 × 360 px, dokładnie 28 KiB. Zachowane proporcje, z ciemnym tłem przy innych proporcjach. Kompresja dobierana jest do zdjęcia. Prawidłowy segment komentarza JPEG wyrównuje końcową wagę do stałego budżetu. Trzy zdjęcia = 84 KiB, po Base64 ok. 112 KiB plus dane przepisu. Rozdzielczość jest celowo ograniczona.
- Eksport automatycznie kompresuje też zdjęcia ze starszych przepisów, bez nadpisywania ich źródłowych plików. Od V8 istniejące zdjęcia w pamięci aplikacji są automatycznie zmniejszane przy aktualizacji (operacja nieodwracalna). Kopia .prze jest kopią przepisu w nowym formacie, nie archiwum oryginalnych zdjęć w pełnej rozdzielczości.
- Motywy Ciemny i AMOLED; kopia zapasowa eksportuje wszystkie przepisy.
- Inteligentny import z URL działa bez usług AI, API, kluczy i opłat tokenowych. Lokalna biblioteka Jsoup analizuje HTML, znaczniki Recipe, pola itemprop, typowe wtyczki oraz nagłówki i listy. Gdy bezpośrednio pobrana strona nie zawiera pełnych danych, Android WebView próbuje wyrenderować publiczną treść z JavaScript. Reguły dla mojewypieki.com i slodkipomysl.pl rozpoznają instrukcje po listach składników i pozwalają wybrać wariant, jeśli rozpoznano kilka. Kwestia Smaku korzysta z danych strukturalnych lub analizy sekcji HTML. Przy niepełnym rozpoznaniu pola, których nie odczytano, pozostają bez zmian. Nic nie jest generowane przez model językowy. Strony blokujące dostęp, wymagające konta lub mające nietypowy układ nadal mogą nie działać.

## Uruchomienie
1. Rozpakuj ZIP, otwórz folder PRZEPISY_AndroidStudio w Android Studio.
2. JDK 17, Android SDK 35, Gradle 8.9, AGP 8.7.3. Wykonaj Gradle Sync; potrzebny dostęp do Maven Central (Jsoup).
3. Zainstaluj jako aktualizację z tym samym podpisem APK. Nie odinstalowuj starej wersji przed wykonaniem kopii.
4. App versionCode 8, versionName 1.5.

## Testy po uruchomieniu
- W Android Studio wykonaj :app:testDebugUnitTest. Testy obejmują standard JSON-LD, zwykłe nagłówki HTML, wtyczki kulinarne i syntetyczne układy wielu wariantów. Testy nie zawierają przepisów skopiowanych z realnych stron.
- Skopiuj test-data/Test_import_V5.prze na telefon. W ustawieniach wybierz import; powinien pojawić się tytuł i kategoria. Powtórz import przez systemowy menedżer plików. Sprawdź również starszy plik V1 i pusty plik testowy.
- Dodaj trzy zdjęcia w różnych proporcjach i rozdzielczościach. Wyeksportuj przepis. W polu photoDataArray po odkodowaniu każde zdjęcie powinno mieć 28672 bajty i 480 × 360 px. Sprawdź też import i automatyczną optymalizację starych zdjęć.
- W kroku uruchom minutnik 15 s, przejdź do następnego kroku: panel znika, ikona z czasem zostaje. Dzwonek powinien zabrzmieć po zakończeniu.
- W edytorze sprawdź adresy:
  - https://mojewypieki.com/przepis/sernik-baskijski
  - https://mojewypieki.com/przepis/biszkopt-bezglutenowy
  - https://slodkipomysl.pl/krem-oreo/
  - https://www.kwestiasmaku.com/kuchnia_polska/wigilia/piernik_wilgotny_szybki/przepis.html
  Porównaj wypełniony formularz ze stroną. Dla stron z kilkoma przepisami wybierz wariant. Struktura stron może się zmieniać.
- Przetestuj wyszukiwanie, ulubione, kalkulator, miniatury, usuwanie zdjęć, edycję, eksport wszystkich oraz powrót z ekranów. W trybie głosowym potrzebny polski głos offline zainstalowany w Androidzie.

## Weryfikacja
Przeprowadzono przegląd plików i strukturę, sprawdzono manifest, zasoby i archiwum ZIP. Próba assembleDebug oraz testDebugUnitTest nie wystartowała: środowisko nie ma Android SDK ani dostępnego Gradle, a pobranie dystrybucji zostało zablokowane przez sieć. Testy JUnit i zachowanie na urządzeniu wymagają uruchomienia w Android Studio.
