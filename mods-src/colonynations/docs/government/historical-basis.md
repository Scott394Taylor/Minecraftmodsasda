# Government v2: Historical Basis appendix

Spec: `01_Government_System_Subagent_Prompt_v2.md` (deliverable 8), under `00_Shared_Project_Rules.md` Rule 1.
Factions, rulers and places in game are fictional. Every office, institution, law, tax and labour system below is
modelled on the named society in the named period. Each claim cites a source that was **opened and read** for this
appendix (December 2026). Where a source only partly supports a claim, the entry says so.

Status words used below:

- **Confirmed**: a cited source states it.
- **Corrected**: the spec's wording was changed to match the sources.
- **Removed**: no source found, or the model's period excludes it; the game does not use it.
- **Labeled departure / simplification**: the game deliberately differs from history, and says so in the codex.
- `UNVERIFIED`: still unchecked; the game does not build a mechanic on it until it is checked (risk register R-G1).

Each heading's anchor (for example `#basis-monarchy`) is what the datapack's `basis` field points to. A unit test
(`GovernmentContentTest`) fails if a government cites an anchor that is missing here.

Presentation limits (Rule 1) apply everywhere: no graphic violence; people are never items or trade listings;
captive or unfree status blocks courtship, romance and marriage; rites involving killing are codex-only; no real
deity or holy figure appears as a character; no tradition is mocked or ranked.

---

<a id="basis-monarchy"></a>
## 1. Monarchy (Kingdom): Angevin England, c. 1150–1300

**How it operated**

- The king's small council (curia regis) travelled with him; government by itineration was the norm. For wider
  advice he summoned a great council of tenants-in-chief. [S1]
- The chancellor kept the Great Seal, headed the chancery (writing office), was usually a cleric and chief royal
  chaplain. Office in England since at least 1066. [S2]
- The constable was originally commander of the royal armies; the office dates from 1139; constable and marshal
  together presided over the court of chivalry. [S3]
- Knight service: land held in return for knights, normally 40 days a year; scutage could be paid instead; in
  England owed to the king. [S4]
- Unfree peasants (serfs) were compelled to cultivate the lord's demesne and owed a share of their grain and use of
  the lord's mill; labour services were abandoned in western Europe by the 14th century. [S5]
- Magna Carta (1215) cl. 12: no scutage or aid without the common counsel of the kingdom; cl. 14: magnates summoned
  with 40 days' notice. By the 12th century general taxation already required baronial counsel. [S6]
- Ransom: Richard I was captured in December 1192, held by Emperor Henry VI and released for 150,000 marks (plus
  surrendering England as a fief). [S7] In the later Hundred Years' War, prisoners of all ranks were ransomed. [S8]
- Succession: in 1170 Henry II had his son crowned king in his own lifetime, "theoretically to rule in association
  with his father"; the young king got no share of real power. [S9] In 1199 Richard I "was succeeded by his brother
  John", while many in Anjou and elsewhere regarded Arthur of Brittany, the son of John's elder brother, as Richard's
  rightful heir. [S10] Primogeniture "was not yet established". [S11, no inline citation in the article]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Royal Decrees under the Chancellor's seal | S2 |
| Fealty: vassal settlements owe levies (40-day service, scutage alternative) | S4 |
| Royal Progress: the ruler's visit raises the town's morale and the ruler's Legitimacy | S1 (itinerant court) |
| Hereditary succession: the ruler names an heir from the family; a rival claimant can contest it | S9, S10, S11 (S11 labeled: no inline citation) |
| Baronial Council: taxes and levies above a threshold need council consent | S6 |
| Labour dues on demesne (serf labour) | S5 |
| Ransom of captured nobles (diplomacy only) | S7, S8 |

- **Simplification:** "Fealty" settlements are faction settlements, not separate lordships.
- Captive labour: **not used**. The model's documented practice is ransom, not labour.

**Spec items:** ransom: confirmed in-period (S7); the spec's late-medieval source (S8) is kept and labeled as a
later period. Vassal military service: **confirmed** (S4). Labour dues of unfree peasants: **confirmed** (S5).
Office names Steward, Master of Works, Court chaplain: Steward and Master of Works remain `UNVERIFIED` as titles;
Chancellor (S2) and Constable (S3) confirmed; "Court chaplain" **corrected** to the chancellor's documented role as
chief royal chaplain (S2), so the spiritual seat is called "Royal chaplain".

**Sources**
- S1 Wikipedia, "Curia regis" (cites Green 1986; Maddicott 2010). https://en.wikipedia.org/wiki/Curia_regis
- S2 Wikipedia, "Lord Chancellor", history section. https://en.wikipedia.org/wiki/Lord_Chancellor
- S3 Wikipedia, "Lord High Constable of England". https://en.wikipedia.org/wiki/Lord_High_Constable_of_England
- S4 Britannica, "Knight service". https://www.britannica.com/topic/knight-service
- S5 Britannica, "Serfdom". https://www.britannica.com/topic/serfdom
- S6 J. Nelson, "Magna Carta and counselling the king", The National Archives, History of Government blog, 15 June
  2015. https://history.blog.gov.uk/2015/06/15/magna-carta-and-counselling-the-king/
- S7 Britannica, "Richard I: Imprisonment". https://www.britannica.com/biography/Richard-I-king-of-England/Imprisonment
- S8 R. Ambühl, *Prisoners of War in the Hundred Years War* (Cambridge UP, 2013); University of Southampton news
  release. https://www.southampton.ac.uk/news/2013/01/soliders-in-the-late-middle-ages.page
- S9 Britannica, "Henry the Young King". https://www.britannica.com/biography/Henry-the-Young-King
- S10 Britannica, "United Kingdom: John (1199–1216)". https://www.britannica.com/place/United-Kingdom/John-1199-1216
- S11 Wikipedia, "Arthur I, Duke of Brittany" (the sentence quoted has no inline citation). https://en.wikipedia.org/wiki/Arthur_I,_Duke_of_Brittany

---

<a id="basis-jarldom"></a>
## 2. Jarldom: Viking-Age Norway and Iceland, c. 900–1050

**How it operated**

- Iceland's Althing was founded in 930 at Þingvellir. Its legislative section (Lögrétta) held the district
  chieftains (goðar) and the lawspeaker, who proclaimed the procedural law each year; it also judged disputes. [S1]
- Coastal districts (skipreiða) each supplied one ship and crew to the levy (leiðangr). First mentioned for Norway
  in 985 skaldic verse; the detailed institution is documented in the 12th–13th centuries, and whether it existed
  in the Viking Age is debated (Lund vs. Bagge). [S2]
- The hird began as an informal retinue of a lord's armed companions and later became the royal household. [S3]
- Skalds composed oral court poetry, 9th–13th centuries, including praise of kings. [S4]
- The Gulating law (written down in the 1000s) let a killer who owned the deed pay compensation; insults and violence
  could be compensated in money. [S5] Icelandic wergild was owed by the killer's kin. [S6]
- Thralls were taken in raids made for that purpose or as prisoners of war; the *Rígsþula* shows them fixing
  fences, dunging fields, tending pigs and goats and digging peat. Owners could free them at any time; self-purchase
  was rare; freed people stayed bound to former owners and were never fully equal to the freeborn. [S7]
- Raiding fitted around the farm year: in the *Orkneyinga saga* (ch. 105) Sveinn Ásleifarson sows in spring, goes
  raiding, is home for the hay and grain harvest in midsummer, then raids again until winter; Egill and Þórólfur,
  raiding in Kúrland one summer, call a truce and trade with their former victims. [S8, labeled: a popular-history
  site retelling sagas written down centuries later]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| The Thing: seasonal assembly approves laws, settles feuds, can reject the jarl | S1 |
| Lawspeaker seat | S1 |
| Retinue: the jarl's armed companions fight well while the hall is fed | S3 (retinue) |
| Ship Levy from coastal settlements | S2 (labeled: Viking-Age date debated) |
| Skald: Legitimacy and Influence | S4 |
| Feud compensation instead of war | S5, S6 |
| Captive labour: farm work only; manumission exit; freed keep an obligation | S7 |
| Raiding and Trading Season (policy): crews raid and trade between sowing and harvest | S8 (labeled), S7 |

- **Labeled simplification:** jarls were usually earls under kings; here a jarl may head an independent faction
  (spec).
- **Labeled simplification:** the Thing is Icelandic in form (Althing); Norwegian law-things (Gulating) were
  similar regional assemblies (S5).
- **Corrected:** the spec's "household guards' Loyalty depends on feasts and gifts". The sources read here confirm
  the retinue (S3) but not gift-giving as its bond, so the retinue's mechanic ties its strength to provisions (design
  section 27; pay is not modelled), and the gift wording is `UNVERIFIED`.

**Spec items:** thralls: confirmed (S7). Compensation for killings: **confirmed** (S5, S6).

**Sources**
- S1 Wikipedia, "Althing". https://en.wikipedia.org/wiki/Althing
- S2 Wikipedia, "Leidang". https://en.wikipedia.org/wiki/Leidang
- S3 Wikipedia, "Hird". https://en.wikipedia.org/wiki/Hird
- S4 Britannica, "Skaldic poetry". https://www.britannica.com/art/skaldic-poetry
- S5 L. Biørnstad and I. P. Nuse, "'Twas dangerous to insult a Viking", ScienceNorway, interviewing A. I. Riisøy
  (University of South-Eastern Norway). https://sciencenorway.no/forskningno-norway-society-culture/twas-dangerous-to-insult-a-viking/1436516
- S6 "Choosing the Avenger: Some Aspects of the Bloodfeud in Medieval Iceland and England", *Law and History Review*
  (American Society for Legal History, 1983), notes 7 and 81. https://cambridge.org/core/journals/law-and-history-review/article/choosing-the-avenger-some-aspects-of-the-bloodfeud-in-medieval-iceland-and-england/9D280501C2531E72AE8A8540CF56D51A
- S7 N. Price, "The Little-Known Role of Slavery in Viking Society", *Smithsonian Magazine*, adapted from *Children of
  Ash and Elm* (2020). https://www.smithsonianmag.com/history/little-known-role-slavery-viking-society-180975597/
- S8 W. R. Short, "Viking Raids", Hurstwic (retelling *Orkneyinga saga* ch. 105 and *Egils saga*). https://hurstwic.org/history/articles/society/text/raids.htm

---

<a id="basis-shogunate"></a>
## 3. Shogunate: Tokugawa Japan, 1603–1868

**How it operated**

- Alternate attendance (sankin kōtai), from 1635 under Iemitsu: daimyo lived in Edo for part of each year and left
  wives and families there when returning to their domains; their debts piled up; virtually abolished in 1862. [S1]
- Domains were assessed in koku of rice (kokudaka); the koku was also the standard for levying military service. [S2]
- The rōjū (4–5 elders, fudai daimyo) were the highest council; they oversaw daimyo, foreign relations and the
  finance, works and city magistrates. [S3]
- Magistrates (bugyō): kanjō-bugyō (finance), jisha-bugyō (temples and shrines), machi-bugyō (cities), sakuji-bugyō
  (works), fushin-bugyō (public works). [S4]
- Seclusion (later called sakoku): foreign trade only with the Chinese and the Dutch; Christianity forbidden. [S5]
- Status order: samurai status was hereditary and samurai were barred from owning land or engaging in business;
  merchants were socially inferior. Since about 1995 scholars treat peasants, artisans and merchants as a
  classification rather than a ranking. [S6]
- The "powerless but prestigious imperial court" appointed Ieyasu shogun in 1603, "thereby acknowledging that this
  most powerful daimyo in Japan was the man officially authorized"; in 1605 he had the title assigned to his son
  Hidetada, "intending thereby to assure that the title was recognized as a hereditary Tokugawa prerogative". [S7]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Alternate Attendance (vassal leaders reside at the capital; lowers rebellion, costs them resources) | S1 |
| Rice Assessment (taxes and levies set by farm output) | S2 |
| Elder Council (rōjū) and magistrate seats | S3, S4 |
| Closed Ports (foreign trade through designated partners only) | S5 |
| Succession hereditary in the ruling house | S7 |
| Ceremonial Throne (imperial court supplies Legitimacy) | S7 (labeled simplification: the court's appointment of the shogun is modelled as a Legitimacy gain) |
| Status order: guards (samurai) cannot take trade jobs | S6 |

- **Corrected:** the spec's "rigid status limits job changes" becomes "samurai status is hereditary and samurai may
  not trade"; commoner occupations are not ranked (S6).
- **Removed:** captive labour. No source places it in the Tokugawa period; Hideyoshi's Korean campaigns (1592–98)
  predate the model.

**Office names:** Finance magistrate (kanjō-bugyō), Works magistrate (sakuji-bugyō), Elder councillor (rōjū),
Temple official (jisha-bugyō): **confirmed** (S3, S4). "Senior retainer" as marshal seat stays `UNVERIFIED`.

**Sources**
- S1 Britannica, "sankin kōtai". https://www.britannica.com/topic/sankin-kotai
- S2 Britannica, "koku". https://www.britannica.com/topic/koku
- S3 Samurai Archives, "Roju". https://samurai-archives.com/wiki/Roju
- S4 Wikipedia, "Bugyō". https://en.wikipedia.org/wiki/Bugy%C5%8D
- S5 Britannica, "national isolation (sakoku)". https://www.britannica.com/topic/sakoku
- S6 Wikipedia, "Edo society". https://en.wikipedia.org/wiki/Edo_society
- S7 C. D. Totman, "Tokugawa Ieyasu: Mastery of Japan", Britannica. https://www.britannica.com/biography/Tokugawa-Ieyasu/Mastery-of-Japan

---

<a id="basis-pharaonic_throne"></a>
## 4. Pharaonic Throne: Old Kingdom Egypt, c. 2575–2130 BCE

**How it operated**

- The vizier (tjaty) was the highest office from the 4th Dynasty; he organised pyramid workforces; the treasury and
  the granary were key institutions. [S1] From the 5th Dynasty viziers oversaw jurisdiction, scribes, archives,
  granaries, the treasury, redistribution and royal building projects. [S2]
- Nomarchs were the chief officials of the provinces (nomes); in famines they provided food. [S3]
- Building "must have relied on drafting vast numbers of men"; estate workers were not free to move and paid dues. [S3]
  Rotating inundation-season labour crews were paid in provisions (spec source). [S4]
- The Palermo Stone records a campaign to Lower Nubia under Snefru [S3] and the height of the yearly Nile flood. [S4]
- Foreign prisoners of war were enslaved (sqr-ꜥnḫ) in the Old Kingdom; the general population was drawn into
  corvée, with exemptions for religious service. [S5] Stadelmann's reading (quoted by Scalf) is that captured people
  from the Nubian and Libyan campaigns were "presumably settled in the thirty-five crown estates". [S6]
- "The descent of kingship was usually from father to son"; ideally the successor was the king's son by the chief
  royal wife; there were occasional coregencies. [S7] "Most pharaohs were the sons of the previous king"; when the
  line broke, a new family or dynasty took over. [S8] Both describe Egyptian kingship in general, not the Old
  Kingdom alone (labeled).
- Weni recorded that Pepi I (6th Dynasty) had him judge, alone and without any vizier or other magistrate, a
  secret case in the royal harem against a royal wife; the charges are not specified. Kanawati counts two
  conspiracies under Pepi I; Callender suggested the wife might have tried to secure the throne for her son
  (a scholar's suggestion, labeled). [S9]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Inundation Corvée (seasonal Great Works bonus, needs food stores) | S3, S4 |
| Vizier seat; Nome Governors per settlement | S1, S2, S3 |
| Ration Economy (wages in food) | S4 |
| Flood Measure (yearly harvest variance in river biomes) | S4 |
| Temple-service exemption from corvée | S5 |
| Hereditary succession: the king's son, ideally by the chief royal wife | S7, S8 (labeled: all periods) |
| Captive labour: farm work on crown estates | S5; S6 **(labeled scholarly inference)** |

**Spec items:** captives put to labour in the Old Kingdom: **confirmed** that POWs were enslaved (S5); the kind of
labour is an inference (S6) and is labeled in the codex.

**Office names:** Vizier confirmed (S1, S2). "Treasury overseer", "Overseer of Works", "High priest", "General"
remain `UNVERIFIED` as exact titles (descriptive English labels).

**Sources**
- S1 UCL Digital Egypt, "Old Kingdom administration". https://www.ucl.ac.uk/museums-static/digitalegypt/administration/ok.html
- S2 Wikipedia, "Vizier (Ancient Egypt)". https://en.wikipedia.org/wiki/Vizier_(Ancient_Egypt)
- S3 Britannica, "Ancient Egypt: The Old Kingdom". https://www.britannica.com/place/ancient-Egypt/The-Old-Kingdom-c-2575-c-2130-bce-and-the-First-Intermediate-period-c-2130-1938-bce
- S4 Royal Ontario Museum, Egyptian labour and the Inundation; "The Palermo Stone". https://www.rom.on.ca/en/node/9047 ; https://rom.on.ca/en/node/9041
- S5 A. Loprieno, "Slavery and Servitude", *UCLA Encyclopedia of Egyptology* 1(1), 2012. https://escholarship.org/uc/item/8mx2073f
- S6 F. Scalf, "Rereading the 7th Count of Snefru in the Palermo Stone", *Göttinger Miszellen* 220 (2009) 89–94. https://isac.uchicago.edu/sites/default/files/uploads/shared/docs/7th_count_of_sneferu_in_the_palermo_stone.pdf
- S7 S. Allen, "Kings and Queens of Egypt", Heilbrunn Timeline of Art History, The Metropolitan Museum of Art
  (October 2004). https://www.metmuseum.org/en/essays/kings-and-queens-of-egypt
- S8 Royal Ontario Museum, "Kings". https://rom.on.ca/en/node/8994
- S9 Wikipedia, "Conspiracies in ancient Egypt" (Weni's account; cites N. Kanawati, *Conspiracies in the Egyptian
  Palace: Unis to Pepy I*, 2003; Callender). https://en.wikipedia.org/wiki/Conspiracies_in_ancient_Egypt

---

<a id="basis-sapa_empire"></a>
## 5. Sapa Empire: Inca Empire (Tawantinsuyu), 15th–early 16th century

**How it operated**

- No common currency and no markets; subjects paid tax in labour (mit'a) that built and kept roads, waystations and
  storehouses (qullqa); chasqui were elite messengers exempt from other labour; kurakas tracked every taxpaying
  household. [S1]
- Four quarters, each under a governor reporting to Cuzco; independent inspectors (tokoyrikoq, "he who sees all")
  checked censuses and officials; decimal grouping; nobles and the queen influenced the choice of heir, rarely
  simply the eldest son. [S2]
- Khipu-keepers kept checks-and-balances accounts at state storage facilities (Inkawasi). [S3]
- Mitma resettlement: groups likely to rebel were broken up and moved far away; resettled people worked as
  specialist farmers, herders, miners and artisans and were set over local populations; a quarter to a third of the
  Andean population may have been moved (numbers debated; Spanish colonial sources are biased). [S4]
- After Huayna Capac's death his sons Huáscar and Atahualpa, half-brothers, fought a civil war, 1529–1532 (dates
  without an inline citation); "they had no clear rules of succession" (Davies 1995). [S5]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Labor Tribute (work turns on state projects) | S1 |
| Storehouse Network (famine relief, redistribution) | S1, S2 |
| Royal Roads and Relay Runners | S1 |
| Quipu-keeper seat (fewer stockouts) | S3 |
| No Internal Market (state-to-state trade only) | S1 |
| Inspector (tokoyrikoq) role in the Overseer of Works seat | S2 |
| Mitma: resettle part of a settlement gained by treaty into loyal settlements of the same climate and replace them with settlers from the most populous ones (Capital Settlements Phase 2 part 2, docs/capitals/design.md 15.4; see institution-audit.md) | S4 |
| Heir chosen by the ruler with nobles' and queen's influence | S2 |

**Spec items:** mitma: **confirmed** (S4).

**Office names:** Quipu-keeper confirmed (S3). "Road warden" has no confirmed Quechua office name; it is a
**labeled descriptive title**. "Royal envoy" and "High priest" stay `UNVERIFIED`.

**Sources**
- S1 E. Arp, "Labor and Power in the Incan Economy", *Michigan Journal of Economics*, 2022. https://sites.lsa.umich.edu/mje/2022/12/19/labor-and-power-in-the-incan-economy/
- S2 M. Cartwright, "Inca Government", *World History Encyclopedia*, 2015. https://www.worldhistory.org/Inca_Government/
- S3 G. Urton and A. Chu, "Accounting in the King's Storehouse: The Inkawasi Khipu Archive", *Latin American
  Antiquity* 26(4), 2015, 512–529. https://www.cambridge.org/core/journals/latin-american-antiquity/article/accounting-in-the-kings-storehouse-the-inkawasi-khipu-archive/417CED6AB7ED0F6D37DC7A3E84F698D5
- S4 R. Davidson, L. Fehren-Schmitz and B. Llamas, "A Multidisciplinary Review of the Inka Imperial Resettlement
  Policy and Implications for Future Investigations", *Genes* 12(2):215, 2021. https://pmc.ncbi.nlm.nih.gov/articles/PMC7913103/
- S5 Wikipedia, "Inca Civil War" (the succession sentence cites N. Davies, *The Incas*, 1995, pp. 180–182; the
  dates sentence has no inline citation). https://en.wikipedia.org/wiki/Inca_Civil_War

---

<a id="basis-polis"></a>
## 6. Polis: Classical Athens, 5th–4th century BCE

**How it operated**

- From 508 BCE a Council (boule) of 500, chosen by lot each year, 50 from each of the ten tribes, aged 30+, drafted
  business (probouleumata) for the Assembly. [S1]
- An annual board of 10 generals (strategoi), elected rather than chosen by lot, re-electable without limit; army
  command after 487 BCE; influence in foreign affairs; treaties needed the Assembly's ratification. [S2]
- Ostracism: leave Attica within 10 days for 10 years, keeping property; first used 488/487, last probably 417. [S3]
- Many boards of ten chosen by lot for a year; liturgies (funding a trireme or a chorus) imposed on the wealthy;
  treasurers of Athena; the Assembly received foreign delegations. [S4]
- Metics were resident aliens (including freed slaves) between visitors and citizens, with limits on marriage and
  property [S5]; they paid the metoikion (12 drachmas a year for men), did military service and liturgies and could
  not own land in Attica without a grant. [S6]
- Laurion: mining was left to slaves; a silver vein found in 483/482 paid, at Themistocles' urging, for 200
  triremes; the state leased mining rights. [S7]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Assembly Votes on war, peace, treaties | S1, S2 |
| Sortition: council seats by lot, so skill varies | S1, S4 |
| Elected Generals: leader = most-elected strategos, yearly re-election | S2 |
| Ostracism: 10-year exile of a councillor or leader | S3 |
| Liturgies: wealthy citizens fund projects | S4 |
| Metics: immigrants live and work without the franchise, pay a residence tax | S5, S6 |
| Captive labour: state silver (emerald) mines only; mine revenue funds the fleet | S7 |

- **Franchise (Rule 1 / spec hard constraint):** Athenian citizenship excluded women, foreigners and enslaved people
  (S5, S6); the Assembly (ecclesia) "became coterminous with the body of male citizens 18 years of age or over" (S8).
  In game the franchise is a config option, `government.polisFranchise`, default **all adult citizens** (who are not
  captives): a **labeled departure**. `HISTORICAL` counts a Polis's adult men only; foreigners have no in-game
  counterpart (labeled simplification). Built in Government Phase 7 part 3 (design section 25.6).
- **Labeled simplification:** "Elected envoys" (the spec says the Assembly elected ambassadors) is `UNVERIFIED`; the
  sources read confirm only that the Assembly received delegations (S4).

**Spec items:** Laurion: confirmed (S7). Metics and liturgies: **confirmed** (S4–S6).

**Sources**
- S1 Britannica, "Boule". https://www.britannica.com/topic/boule-ancient-Greek-council
- S2 Britannica, "Strategus". https://www.britannica.com/topic/strategus
- S3 Britannica, "Ostracism". https://www.britannica.com/topic/ostracism
- S4 University of Vermont course notes, "Athenian Democracy". https://www.uvm.edu/~jbailly/courses/clas21/notes/atheniandemocracy.html
- S5 Britannica, "Metic". https://www.britannica.com/topic/metic
- S6 Wikipedia, "Metic" (metoikion figure cites R. F. Kennedy, *Immigrant Women in Athens*, 2014). https://en.wikipedia.org/wiki/Metic
- S7 Livius, "Laurion". https://www.livius.org/articles/place/laurion/
- S8 Britannica, "Ecclesia". https://www.britannica.com/topic/Ecclesia-ancient-Greek-assembly

---

<a id="basis-merchant_republic"></a>
## 7. Merchant Republic: Republic of Venice, c. 1310–1500

**How it operated**

- The doge normally ruled for life; election rules of 1268 (in force to 1797) alternated lot and vote: 30 Great
  Council members by lot, reduced to 9, who named 40, and so on to 41 electors; the doge was kept under strict
  surveillance. [S1] The rounds were 30→9→40→12→25→9→45→11→41, with 25 votes of the 41 needed. [S2]
- The Council of Ten was created in 1310 after the Tiepolo plot, with exceptional powers, to police the patrician
  order and defend the regime. [S3]
- The Arsenal, a government-controlled factory for ships and weapons, was established in 1104. [S4]
- Merchant galley convoys (mude), 1315–1533: the state provided 2–5 galleys per voyage and leased them to merchant
  companies by public auction (incanto) under Senate rules. [S5]
- Venice fought its land wars with condottieri hired under contract (condotta); Carmagnola led Venice's wars and was
  executed in 1432. [S6]
- The Patriarchate of Venice was created in 1451; the Senate elected the patriarch. [S7]
- Venetian merchants took part in the Balkan and Black Sea slave trades (Sudak, Tana), mainly supplying domestic
  servants in Italy and slave soldiers to Mamluk Egypt; the trade shrank after 1453 and the Ottoman conquest of the
  Crimea in 1475. [S8]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Doge Election (multi-round lot and vote; slow, capture-resistant) | S1, S2 |
| Great Council approvals | S1 |
| Council of Ten (counter-espionage, Stability) | S3 |
| Arsenal (state shipyard and arms works: fast building; no ships in play) | S4 |
| State Convoys (trade routes auctioned to merchant citizens) | S5 |
| Hired Companies (war armies cost the treasury) | S6 |

- **Codex only (Rule 1, people are never items):** the slave trade (S8) is recorded in the codex and this appendix.
  No mechanic trades, lists or prices people. Captive labour is **not used**.
- **Corrected:** spiritual seat "Patriarch's office" exists only from 1451 (S7); the in-game title is "Patriarch",
  and the codex notes the 1451 date.
- "Trading Posts by treaty" stays `UNVERIFIED` (not checked).

**Sources**
- S1 Wikipedia, "Doge (title)". https://en.wikipedia.org/wiki/Doge_(title)
- S2 Internet Medieval Sourcebook (Fordham), "The Election of the Doge of Venice", from E. M. Tappan (ed.), *The
  World's Story* V (1914) 51–54. https://sourcebooks.web.fordham.edu/source/dogesvenice.asp
- S3 Britannica, "Council of Ten". https://www.britannica.com/topic/Council-of-Ten-Venetian-political-organization
- S4 T. F. Thomas, "Arsenale", *World History Encyclopedia*, 2025. https://www.worldhistory.org/article/2776/arsenale/
- S5 "Muda (convoy)" (mirror of the Wikipedia article; cites B. Doumerc, "Il dominio del mare", *Storia di Venezia*
  IV, 1996; S. Montemezzo 2012). https://wikimili.com/en/Muda_(convoy)
- S6 Britannica, "Condottiere". https://www.britannica.com/topic/condottiere
- S7 Wikipedia, "Patriarch of Venice". https://en.wikipedia.org/wiki/Patriarch_of_Venice
- S8 Wikipedia, "Venetian slave trade" (cites *Cambridge World History of Slavery* vol. 2; Roşu 2021; Phillips 1985). https://en.wikipedia.org/wiki/Venetian_slave_trade

---

<a id="basis-clan_chiefdom"></a>
## 8. Clan Chiefdom: Gaelic Ireland, c. 1250–1600

The spec names "Gaelic Ireland and the Scottish Highlands". Rule 1 asks for one model and one period, so the model
is **late-medieval Gaelic Ireland**; the Highland (Caledonia) styling is a **labeled extension** of a related Gaelic
culture.

**How it operated**

- Tanistry: the heir (tanist) was chosen with the king, "the eldest and most worthy of the same blood" (brother,
  nephew or cousin); abolished in Scotland in the early 17th century. [S1]
- Brehons were arbitrators and expounders of the law; reparations were paid to the victim's family. [S2] A killer paid
  a fixed body-fine (éraic) and an honour-price to the kin; Brehon law was outlawed in stages (Statutes of Kilkenny
  1367, surrender and regrant) and superseded in the 17th century. [S3]
- Cattle were the main form of wealth; the cattle raid was a social institution; fosterage bound families and
  allies; poets (filí) praised the king and satirized injustice; masters (ollam) were hereditary. [S4]
- "Slavery in Ireland had died out by 1200." [S4]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Tanistry (heir named from kin during the chief's life; contests possible) | S1, S4 |
| Brehon Judges (compensation settles grievances; Tension comes with module 04) | S2, S3 |
| Poet: praise or satire shifts Legitimacy | S4 |
| Cattle Wealth; cattle raids as low-level hostility | S4 |
| Fosterage (platonic only; Relationship addon) | S4 |

- **Removed:** captive labour and slavery. The model period begins after slavery had died out (S4).
- **Kept `UNVERIFIED`, not implemented:** hostages given to overlords (only passing mentions found).

**Sources**
- S1 Britannica, "Tanistry". https://www.britannica.com/topic/tanistry
- S2 Britannica, "Brehon laws". https://www.britannica.com/topic/Brehon-laws
- S3 Wikipedia, "Early Irish law". https://en.wikipedia.org/wiki/Early_Irish_law
- S4 Wikipedia, "Gaelic Ireland" (cites K. Nicholls). https://en.wikipedia.org/wiki/Gaelic_Ireland

---

<a id="basis-holy_lordship"></a>
## 9. Holy Lordship: Classic-period Maya city-states, c. 250–900 CE

**How it operated**

- Divine kingship (k'uhul ajaw); council houses (popol nah) where rulers and lineage heads deliberated; a Terminal
  Classic shift toward shared council rule (spec sources, kept). [S1–S3]
- Courts held titles such as sajal, ajk'uhuun, ti'huun, yajaw k'ahk' and the undeciphered "banded bird"; courts
  combined them differently, and only one polity is known to have held all five. [S4]
- Captives were a common theme on Late Classic monuments; texts show a variety of fates, so monuments are a poor
  guide to what happened to them. [S5]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Divine Kingship / Council Rule modes; crisis can shift to Council Rule | S1–S3 |
| Subordinate Lords (sajal) for secondary settlements | S4 |
| Monument Records (captures and reigns raise Legitimacy) | S5 |
| Overlordship among city-states | spec source S2 (`UNVERIFIED` detail) |

- **Captives:** taken in war and recorded on monuments: **confirmed** (S5). **Not put to labour** (no documented
  labour; S5 says fates varied). Exits: exchange and release.
- **Codex only:** any rite involving killing or bloodletting (S5 discusses sacrifice) is never performed by NPCs.

**Office names:** Subordinate lord (sajal) confirmed (S4). "Treasurer of tribute", "Master of works", "War captain"
and "Scribe of records" stay `UNVERIFIED` as descriptive labels.

**Sources**
- S1 Halperin et al., Ucanal council house, *Antiquity* (spec source). https://www.cambridge.org/core/product/262FF8752F379E82E1CC1F25A2083615
- S2 *Antiquity* news, "Ancient architecture shows public opinion influenced Maya divine kings" (spec source). https://www.antiquity.ac.uk/news/2026/ancient-architecture-shows-public-opinion-influenced-maya-divine-kings
- S3 Fash et al., Copán popol nah, *Ancient Mesoamerica* (spec source). https://www.cambridge.org/core/journals/ancient-mesoamerica/article/maya-community-buildings-two-late-classic-popal-nahs-at-copan-honduras/3A0BA709BEA205DFB54237252E499F79
- S4 University of Cincinnati news on S. E. Jackson, *Politics of the Maya Court* (University of Oklahoma Press, 2013). https://uc.edu/news/articles/legacy/enews/2013/06/uc-research-describes-how-maya-court--and-its-occasionally-exotic-members--tried-to-save-society.html
- S5 C. C. Earley, "Warfare, Sacrifice, and the Captive Body in Late Classic Maya Sculpture", *Ancient Mesoamerica*
  34(1), 2023. https://www.cambridge.org/core/journals/ancient-mesoamerica/article/warfare-sacrifice-and-the-captive-body-in-late-classic-maya-sculpture/DF088F2979788BFF06B34A8CDDDEB1E0

Note: S1–S3 were checked by the spec's author; this pass did not re-open them.

---

<a id="basis-ecclesiastical_principality"></a>
## 10. Ecclesiastical Principality: prince-bishoprics of the Holy Roman Empire, 13th–16th century

**How it operated**

- Prince-bishops were elected by their cathedral chapters and held spiritual and temporal authority; princely
  status confirmed in 1220 and 1232; market and minting rights; abolished in 1803. [S1]
- Lay advocates (Vogt, advocatus ecclesiae) protected church institutions, held their courts and led their
  men-at-arms, in return for supplies, services or a share of church property. [S2]
- Tithes: a tenth of income in money or produce, enforced by secular law from the 8th century, supporting clergy,
  churches and the poor. [S3]
- Labour services on lords' demesnes (serfdom) [S4]; church lords held demesnes like lay lords (general manorial
  practice; **labeled** as general, not prince-bishopric-specific).

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Chapter Election (no dynasty) | S1 |
| Tithes fund the treasury | S3 |
| Church Estates as land base, with labour dues | S1, S4 |
| Almonry: charity eases unhappiness, above all in famine | S3 (tithe for the poor) |
| Lay protector (Vogt) leads the military seat | S2 |
| Holy Days | owned by Religion (07) |

**Office names:** "Lay protector's captain" **corrected** to "Advocate (Vogt)" (S2). "Almoner and treasurer",
"Cathedral works master", "Chapter envoy" stay `UNVERIFIED` as descriptive labels.

**Sources**
- S1 H. Tüchle, "Prince-bishop", *New Catholic Encyclopedia* (via Encyclopedia.com). https://encyclopedia.com/religion/encyclopedias-almanacs-transcripts-and-maps/prince-bishop
- S2 Wikipedia, "Advocatus" (cites 1911 Britannica; 1913 Catholic Encyclopedia; C. West 2009). https://en.wikipedia.org/wiki/Advocatus
- S3 Britannica, "Tithe". https://www.britannica.com/topic/tithe
- S4 Britannica, "Serfdom". https://www.britannica.com/topic/serfdom

---

<a id="basis-mining_free_town"></a>
## 11. Mining Free Town: Kutná Hora, c. 1300–1547

**How it operated**

- Silver mined from 1260; in 1300 Wenceslaus II issued the royal mining code (Ius regale montanorum); the town
  became the seat of the central mint striking Prague groschen; flooding in the deepest mines and thinning ore cut
  production in the 1530s; the main zone closed in 1543 and groschen production ended in 1547. [S1]
- The mint was consolidated at the Italian Court after Wenceslaus II's reform; the office of supreme master minter
  lasted to the 18th century. [S2]
- Under the code (as summarised by Kutišová, a law thesis): the king's share (urbura) was one-eighth, later
  one-tenth; urburers were the highest royal mining officials; a mining court needed an urburer and two sworn
  assessors; a mine was divided into 32 shares held by owners' companies; workers were paid wages, on time, or could
  claim shares they had worked; the mintmaster (mincmistr) became the central royal official. [S3] (secondary,
  thesis: since Phase 7 no mechanic rests on S3 alone; the points the mechanics use are in S5.)
- Britannica describes the code as a model for central European mining law. [S4]
- Bulín, a published legal-history study of the code's fourth book (procedure), in Czech: the code (*Ius regale
  montanorum*, *Constitutiones juris metallici*) is the first Bohemian law with the character of a true code (p. 86);
  shareholders inherited or bought single mine shares (kuksy) and formed elaborately organised mining companies
  (těžařstva), while the work in the mines was done "mostly as wage labourers" ("většinou jako námezdní dělníci"),
  and the royal urbura brought the crown great income (p. 89); among the code's subjects are the search right
  (*de stollonibus quaerentibus*), the grants of mines (*concessiones*) (p. 93), "the so-called mining freedom, the
  search right, the right of priority of discovery" and what income the king has from granted mines (p. 96); the
  urburer, or a judge he appoints, may sit in the mining court only with at least two sworn jurors present (p. 93),
  and only the jurors find the law (p. 98); smiths, miners and other workers could sue for withheld wages in the
  summary procedure ("žaloby kovářů, havířů a jiných dělníků o zadrženou mzdu", p. 103). Bulín does not give the
  urbura's fraction or the number of shares in a mine; those stay with S3 and no mechanic uses them. [S5]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Mining Freedom: claims and shares, royalty (urbura) to the treasury | S5 (S3 adds the fraction, not used) |
| Mining Court resolves disputes | S5 |
| Mint: ore to emerald coinage (rate from 06 Economy) | S1, S2 |
| Ore Depletion and Flooding | S1 |
| Wage labour in the mines | S5 |

- **Labeled departure:** Minecraft has no silver; emeralds stand in for silver coinage.
- **Labeled departure:** the town, mines and mint answered to the Bohemian crown; here it is an independent
  chartered town whose burgher council chooses the Mintmaster (spec).
- S3 is a student thesis. Phase 7 (R-G3, resolved) checked its points against a published study (S5): claims and
  mining freedom, shares held by companies, the king's income, the mining court and wage labour are in S5, and the
  institutions now cite S5. The urbura's fraction (one-eighth, later one-tenth) and the 32 shares are in S3 only;
  they stay labeled "secondary (thesis)" and no mechanic uses them.

**Spec items:** wage labour: **confirmed** (S5; S3 agrees). Royal mining code: confirmed (S1); the spec cited
Britannica, but the Britannica entry read for this appendix only calls it a model for other mining laws (S4).

**Sources**
- S1 Wikipedia, "Kutná Hora" (cites the town's history and UNESCO). https://en.wikipedia.org/wiki/Kutna_Hora
- S2 Wikipedia, "Italian Court". https://en.wikipedia.org/wiki/Italian_Court
- S3 A. Kutišová, *Ius regale montanorum a mincovní reforma*, diploma thesis, Faculty of Law, University of West
  Bohemia, Plzeň, 2013. https://dspace5.zcu.cz/bitstream/11025/9546/1/Ius%20regale%20montanorum%20%20a%20mincovni%20reforma.pdf
- S4 Britannica, "Ius Regale Montanorum". https://britannica.com/topic/Ius-Regale-Montanorum
- S5 H. Bulín, "Nejstarší kodifikace procesního práva v Čechách (Poznámky ke IV. knize horního zákoníku Václava
  II.)", *Právněhistorické studie* 2 (1956), from p. 85 (Charles University, Karolinum archive; in Czech).
  https://karolinum.cz/data/clanek/16315/PHS_2_1_0085.pdf (issue listing:
  https://karolinum.cz/en/journal/pravnehistoricke-studie/year-2/issue-1/issue-year-1956)

---

<a id="basis-military_order_state"></a>
## 12. Military Order State: the Teutonic Order in Prussia, c. 1230–1525

**How it operated**

- The grand master was assisted by a grand commander (deputy), a marshal (arms and war), a hospitaller (medical
  care), a keeper of the wardrobe (drapier) and a treasurer; holdings formed provinces (Balleien) under land
  commanders; the chapter elected grand masters (1498, 1511 recorded). [S1]
- The conquest of Prussia began in 1231–33 under Hermann Balk with volunteer laymen from Germany; most of the native
  Prussian population was killed, especially in the 1261–83 rebellion; German peasants were brought in. [S1, S2]
- The campaigns aimed to Christianize the Prussians under duress; the Treaty of Christburg (1249) gave converts
  liberties, partly lost after the uprising. [S3]
- Tannenberg (Grunwald), 15 July 1410, was a disastrous defeat; Albrecht turned Prussia into a secular duchy. [S1]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Chapter Election of the Grand Master | S1 |
| Officer seats map one-to-one to the council | S1 |
| Commanderies (each settlement a fortified house under a commander) | S1 |
| Recruitment from outside (members by vow, not birth) | S1 (recruits from Germany); vows `UNVERIFIED` |
| Conquest with conversion pressure on conquered settlements (Religion 07) | S2, S3 |

- **Presentation (Rule 1):** the conquest's killings are recorded in the codex as history, never depicted.
- **Not applicable:** the jizya (spec; Rule 1).

**Spec items:** conquest and conversion of the Prussians: **confirmed** (S1–S3).

**Sources**
- S1 "Teutonic Knights", *New Catholic Encyclopedia* (via Encyclopedia.com). https://www.encyclopedia.com/religion/encyclopedias-almanacs-transcripts-and-maps/teutonic-knights
- S2 Britannica, "Teutonic Order". https://www.britannica.com/topic/Teutonic-Order
- S3 Wikipedia, "Prussian Crusade" (cites E. Christiansen; M. Wyatt). https://en.wikipedia.org/wiki/Prussian_Crusade

---

<a id="basis-sultanate"></a>
## 13. Sultanate: Ottoman Empire, 15th–16th century

**How it operated**

- Jizya: paid by non-Muslim men of means, who received protection of life and property and the right to practise
  their religion; the poor, the elderly, women, serfs, religious functionaries and the mentally ill generally did
  not pay; ʿUmar exempted a tribe that agreed to serve in the army. [S1] In the Ottoman Empire the cizye was paid by
  Christian and Jewish subjects and was a major revenue; in 1585 about 2,000 villagers near Debar revolted over an
  increase; a 1686 register lists a third of the previous year's payers as fugitives. [S2]
- Devshirme: first recorded 1438; boys about 7–20 from Christian subjects, taken every 3–4 years (sometimes yearly);
  orphans, only sons, married men, Muslims (except Bosnians), Jews and the major cities were exempt; recruits were
  converted; Muslims were admitted from 1594; it effectively stopped by 1648 and was abolished early in Ahmet III's
  reign. [S3]
- The state took one-fifth of slaves captured in war; the first Janissary units came from prisoners of war and
  slaves; Janissaries were salaried (3 akçe a day under Ahmet I), received accession donatives, first revolted for pay
  in 1449, and could not marry before retirement until 1566; their commander was the ağa. [S4]
- Timars: grants of revenue in return for service, often in place of salaries; the ruling class and the subject
  reaya; communities with considerable autonomy. [S5, S6]
- The Imperial Council (Divan) was chaired by the Grand Vizier from Mehmed II's reign; members included viziers,
  kadıaskers, defterdars (treasurers) and the nişancı. [S7]
- Millet: "no such system existed in the fifteenth century" (Braude); before the 19th century communities had
  significant autonomy without a systematic structure. [S8]
- Succession: open succession among the sultan's sons, who held provincial governorships; the first to seize the
  capital usually ruled; fratricide on accession was practised. [S9]

**Mechanics and their basis**

| Mechanic | Basis |
|---|---|
| Jizya: per-head emerald tax on adult men of a protected religion; exempt poor, elderly, women, religious functionaries; payers keep their religion and are exempt from the guard levy | S1, S2 |
| Conversion to the state religion ends the payment | **labeled inference** from dhimmi status (S1 does not state it) |
| Devshirme Levy: periodic levy of subject-faith citizens into Janissary or palace training | S3 |
| Janissary Corps: salaried elite guards, Loyalty depends on pay | S4 |
| Ruler's fifth of war captives (pençik) | S4 |
| Timar Grants: settlements granted to cavalry commanders for service | S5, S6 |
| Grand Vizier presides over the Divan | S7 |
| Communal autonomy for protected religions | S8 (**corrected**: not a formal "millet system") |
| Open dynastic succession among sons with provincial governorships | S9 |

- **Labeled simplification (spec):** the levy applies only to citizens at the moment they come of age; the mechanic
  never acts on child citizens.
- **Built (Government Phase 7 part 2, design section 24):** jizya, devshirme levy, Janissary corps (pay, Loyalty,
  accession donative, revolt for pay) and the ruler's fifth, in towns Colony Nations simulates. **Stand-in until the
  Religion module (07):** the share of a town's people of a protected religion is a game number
  (`government.sultanate.protectedShare`), not a historical figure. "Major cities were exempt" (S3) is read as the
  capital and City-tier towns. Payers' exemption from the guard levy and conversion ending the payment wait for real
  citizens (part 3) and module 07.
- **Codex only (Rule 1):** fratricide is recorded, never performed by an NPC; succession contests resolve as
  political events.
- **Event basis:** "Jizya exemption dispute" and "Resistance to the devshirme levy" draw on S2 (1585 revolt, fugitives)
  and S3 (exemptions).

**Spec items:** pençik: **confirmed** (S4). Timar: **confirmed** (S5, S6). Grand Vizier and Divan: **confirmed**
(S7). Millet: **corrected** (S8). Succession: **confirmed** (S9).

**Office names:** Chief treasurer (Baş defterdar; S7 confirms defterdars), Commander of the Janissaries (ağa; S4),
Grand Vizier (S7): confirmed. "Chief architect" and "Chief religious authority" stay `UNVERIFIED`.

**Sources**
- S1 Britannica, "Jizya". https://www.britannica.com/topic/jizya
- S2 Wikipedia, "Taxation in the Ottoman Empire" (cites Zürcher 2010; F. Acun 2002; N. Malcolm). https://en.wikipedia.org/wiki/Taxation_in_the_Ottoman_Empire
- S3 Wikipedia, "Devshirme" (cites S. Shaw 1976; H. İnalcık; C. Kafadar; others). https://en.wikipedia.org/wiki/Devshirme
- S4 Wikipedia, "Janissary" (one-fifth tax cites C. Kafadar 1995; marriage cites Cleveland and Bunton 2013). https://en.wikipedia.org/wiki/Janissary
- S5 Britannica, "Timar". https://www.britannica.com/topic/timar
- S6 Britannica, "Ottoman Empire: Classical Ottoman society and administration". https://www.britannica.com/place/Ottoman-Empire/Classical-Ottoman-society-and-administration
- S7 Wikipedia, "Imperial Council (Ottoman Empire)". https://en.wikipedia.org/wiki/Imperial_Council_(Ottoman_Empire)
- S8 Wikipedia, "Millet (Ottoman Empire)" (cites B. Braude, "Foundation Myths of the Millet System"). https://en.wikipedia.org/wiki/Millet_(Ottoman_Empire)
- S9 Wikipedia, "Ottoman dynasty" (cites D. Quataert 2005; H. E. Çıpa 2017). https://en.wikipedia.org/wiki/Ottoman_dynasty

---

<a id="basis-events"></a>
## Government events (spec 01 deliverable 5; design section 22)

An event for named governments is a historical claim: it cites sources of those governments' sections above, and
its in-game note says what the source documents and what is a **game situation** (the event's trigger, choices and
numbers are always game balance). Events for any government (holy day, corruption scandal, bumper harvest, council
feud, burden of war, hunger in the towns) make no claim and cite nothing. `tools/validate_data.py` and
`GovEventsTest` check every citation.

| Event | Governments | Basis | What the source documents / what is labeled |
|---|---|---|---|
| A disputed succession | Monarchy | Monarchy S10, S11 | 1199: John succeeded while many held Arthur the rightful heir; primogeniture not yet established (S11 uncited sentence, labeled) |
| A plot in the royal household | Pharaonic Throne | Pharaonic S7, S9 | Weni's secret harem trial under Pepi I; the plot's aim is not stated (labeled), Callender's succession reading is a suggestion |
| A rival court | Sapa Empire | Sapa S2, S5 | Huáscar and Atahualpa's civil war after Huayna Capac's death; no clear succession rules |
| The barons demand concessions | Monarchy | Monarchy S6 | Magna Carta cl. 12, counsel before scutage or aid |
| A challenge at the Thing | Jarldom | Jarldom S1, S5 | the Althing judged disputes; compensation settled insults; the challenge is a game situation |
| A vassal lord fails to attend | Shogunate | Shogunate S1 | alternate attendance and daimyo debts; open refusal is a game situation |
| A poor flood year | Pharaonic Throne | Pharaonic S4, S3 | the Palermo Stone records flood heights; nomarchs fed the people in famines |
| A storehouse shortfall | Sapa Empire | Sapa S1, S3 | state storehouses kept by labour tax; khipu accounts; the shortfall is a game situation |
| An ostracism vote | Polis | Polis S3 | ostracism: 10 days to leave, 10 years, property kept |
| A deadlocked election | Merchant Republic | Merchant Republic S1, S2 | the 1268 rounds, 25 of 41 electors; a deadlock is a game situation |
| A contested tanist | Clan Chiefdom | Clan S1, S2, S4 | tanistry "most worthy of the same blood"; brehons arbitrated; fosterage |
| The divine king's standing fails | Holy Lordship | Holy Lordship S1–S3 | shift toward council rule (spec sources, checked by the spec's author) |
| A disputed chapter election | Ecclesiastical Principality, Military Order State | Ecclesiastical S1, Military Order S1 | elections by chapters; a dispute is a game situation |
| The deep mines flood | Mining Free Town | Mining S1 | flooding of the deepest mines in the 1530s |
| A jizya exemption dispute | Sultanate | Sultanate S1, S2 | exemptions; the 1585 revolt near Debar over an increase |
| Resistance to the levy | Sultanate | Sultanate S3, S2 | devshirme exemptions; fugitives in the 1686 register |
| Captives flee | Jarldom, Polis, Pharaonic Throne | Jarldom S7, Polis S7, Pharaonic S5 | captive labour in each model (see the table below) |
| A ransom offer | Monarchy | Monarchy S7, S8 | Richard I's ransom; ransom at all ranks later (labeled later period) |

Captives flee and the ransom offer happen since Phase 7 part 1 (design section 23.6), the jizya exemption dispute and
resistance to the levy since part 2 (design section 24.5).

## Captive labour: which governments may use it (section 1.5)

Only where the model documents it, and only the documented work:

| Government | Captive labour | Work | Exits | Basis |
|---|---|---|---|---|
| Jarldom | yes | farm (fences, fields, livestock, peat) | manumission (freed keep an obligation), ransom, exchange | Jarldom S7 |
| Polis | yes | state (emerald) mines only | ransom, exchange | Polis S7 |
| Pharaonic Throne | yes | farm on crown estates (**labeled inference**) | exchange | Pharaonic S5, S6 |
| Monarchy | no (ransom only) | none | ransom, exchange | Monarchy S7, S8 |
| Sultanate | no labour; the ruler's fifth of captives feeds the Janissary corps (adults only) | guard training | ransom, exchange | Sultanate S4 |
| Holy Lordship | captives recorded on monuments, no labour | none | exchange, release | Holy Lordship S5 |
| All others | no | none | ransom, exchange | removed or not documented |

Rule 1 limits apply in every row: never children (labeled departure), never items or listings, never courtship,
romance or marriage, no graphic depiction. Config `government.captives.enableCaptiveLabor` (default on) switches the
labour off; `government.captives.enabled` switches captives off altogether. Phase 7 part 1 builds these rows for the
abstract captives of simulated towns (design section 23); part 2 builds the Sultanate row (the ruler's fifth joins the
Janissary corps, design section 24.4); part 3 makes captives real citizens of the holder's loaded capital (design
section 25): adults only, never guards, only the MineColonies job of the documented work (farm: farmer, mine: miner),
no partner, and refused by Colony Relations' romance gate. MineColonies' job names are game stand-ins for the
documented work (a "farmer" for Norse farm work or crown-estate fields, a "miner" for Laurion's silver mines).

## Source quality notes

- Encyclopedias (Britannica, New Catholic Encyclopedia), university and museum pages and peer-reviewed articles are
  the main sources. Wikipedia is used where it cites scholarship, and the scholarly source is named.
- The University of Vermont page (Polis S4) has no named author; its points are also in Britannica S1–S3, except the
  treasurers and boards of ten.
- The Kutná Hora details first came from a student thesis (S3); since Phase 7 the mechanics cite Bulín's published
  study (S5), and the two points found only in the thesis stay labeled and unused.
- `UNVERIFIED` items left after this pass are listed in [risks-and-questions.md](risks-and-questions.md) (R-G1).

---

<a id="basis-goals"></a>
## 14. Documented aims: faction goal weights (Factions module, spec 02 section 3.2)

Spec 02 asks that "each goal's weight for each government must cite documented aims of that government's model in
the Historical Basis appendix". A goal's government weight is a claim that the model pursued that aim. The scale:

- **2.0**: a cited source documents it as a main aim or activity of the model.
- **1.5**: a cited source documents it as a secondary or partial aim, or the fit is debated (labeled).
- **0.5**: a cited source documents that the model opposed it.
- **1 (not listed)**: no documented aim found; the goal is neutral for that government. This is not a claim that the
  model never pursued it.

Sources S1–S9 below are those of the government's own section above; G1–G9 were opened and read for this section
(December 2026). Climate, terrain, culture, trait and personality modifiers and every action, factor and need
multiplier are game-balance values, not historical claims.

| Goal | Government | Weight | Basis | What the source documents |
|---|---|---|---|---|
| Territorial Expansion | Military Order State | 2.0 | Military Order S1, S2 | Conquest of Prussia from 1231–33 |
| Territorial Expansion | Sapa Empire | 2.0 | G1 | Pachacuti "initiated the swift, far-ranging expansion of the Inca state" |
| Territorial Expansion | Sultanate | 2.0 | G5 | Mehmed II's campaigns after 1453 (Balkans, Anatolia, Crimea, Otranto) |
| Maritime Commerce | Merchant Republic | 2.0 | Merchant Republic S5 | State galley convoys (mude) leased to merchant companies, 1315–1533 |
| Maritime Commerce | Jarldom | 1.5 | G2 | "Skilled and successful traders"; trading centres Ribe, Kaupang, Hedeby, Birka |
| Maritime Commerce | Shogunate | 0.5 | Shogunate S5 | Seclusion: foreign trade only with the Chinese and the Dutch |
| Raiding and Tribute | Jarldom | 2.0 | Jarldom S7, G2 | Raids made to take captives (S7); wealth "by plunder, tribute, and conquest" (G2) |
| Raiding and Tribute | Clan Chiefdom | 1.5 | Clan Chiefdom S4 | The cattle raid was a social institution |
| Monumental Legacy | Pharaonic Throne | 2.0 | Pharaonic S1, S2 | Viziers organised pyramid workforces and royal building projects |
| Monumental Legacy | Holy Lordship | 1.5 | Holy Lordship S5 | Captives a common theme on Late Classic monuments (partial: monuments as political record) |
| Faith Propagation | Military Order State | 2.0 | Military Order S3 | The campaigns aimed to Christianize the Prussians under duress |
| Faith Propagation | Ecclesiastical Principality | 1.5 | G6 | Albert of Riga, bishop and Prince of the Empire, set out to convert the pagan inhabitants (labeled below) |
| Self-Sufficient Seclusion | Shogunate | 2.0 | Shogunate S5 | Seclusion policy (later called sakoku) |
| Mineral Wealth | Mining Free Town | 2.0 | Mining Free Town S1, S3 | Silver mining, the central mint and the royal mining code |
| Mineral Wealth | Polis | 1.5 | Polis S7 | Laurion silver paid for 200 triremes; the state leased mining rights |
| Hegemony | Monarchy | 2.0 | Monarchy S4, G3 | Knight service owed by vassals (S4); William the Lion became Henry II's liegeman for Scotland in 1174 (G3) |
| Hegemony | Holy Lordship | 1.5 | G8 | A few Maya states held sway over others; Calakmul's allies "effective vassals" (labeled: debated) |
| Hegemony | Sultanate | 1.5 | G4 | Vassal and tributary states (Wallachia, Moldavia, the Crimean Khanate) |
| Hegemony | Polis | 1.5 | G7 | The Delian League became an Athenian empire (treasury moved to Athens 454 BCE) |
| Homeland Defense | Clan Chiefdom | 2.0 | G9, Clan Chiefdom S4 | Gaelic lords rebuilt power in forested regions, frontiers stable by 1400 (G9); fosterage bound families and allies (S4) |
| Civic Prestige | Polis | 2.0 | Polis S1, S2, S4 | Council by lot, elected generals, liturgies funding a chorus |
| Civic Prestige | Merchant Republic | 1.5 | Merchant Republic S1 | The doge was elected through rounds of lot and vote |
| Provisioning and Infrastructure | Sapa Empire | 2.0 | Sapa S1 | Mit'a labour built and kept roads, waystations and storehouses |
| Provisioning and Infrastructure | Pharaonic Throne | 1.5 | Pharaonic S1, S3 | Treasury and granary key institutions; nomarchs provided food in famines |

Every government has at least one goal above 1 (the data validator and `GoalsTest` check this).

- **Spec fit not sourced, kept at 1:** spec 02 lists the Sultanate under Faith Propagation. This pass found no source
  read here that documents it as an aim of the 15th–16th-century model, so the weight stays 1 (`UNVERIFIED`, risk
  R-F22).
- **Labeled:** G6 is a Baltic frontier bishopric (Riga, 1201–1229), not one of the Rhine and Main prince-bishoprics
  the government section models; it is used because it documents a prince-bishop's aim of conversion. Hence 1.5.
- **Labeled:** G8 is a preliminary 1994 paper; its readings of the inscriptions are "not universally accepted" in the
  paper's own words. Hence 1.5.
- **Labeled simplification:** spec 02's "emerald-bearing mountains raise Mineral Wealth" is implemented as a mountain
  terrain modifier (1.4). In vanilla Minecraft emerald ore generates only in the mountain biome group (Jagged Peaks,
  Frozen Peaks, Stony Peaks, Snowy Slopes, Grove, Meadow, Windswept Forest, Cherry Grove and windswept variants:
  https://www.minecraftmaps.com/tools/ore-distribution/emerald, a game fact, not history). No deposit is checked.
- **Labeled simplification:** raids are abstract diplomatic incidents (a bad incident: an Opinion loss recorded in the
  ledger), never violence against citizens (spec 00 presentation limits).

**Sources**
- G1 Britannica, "Pachacuti Inca Yupanqui". https://www.britannica.com/biography/Pachacuti-Inca-Yupanqui
- G2 Wikipedia, "Trade during the Viking Age" (cites A. Winroth 2014; G. Williams et al. 2014; National Museum of
  Denmark 2013). https://en.wikipedia.org/wiki/Trade_during_the_Viking_Age
- G3 Wikipedia, "Treaty of Falaise" (1174; annulled by the Quitclaim of Canterbury, 1189). https://en.wikipedia.org/wiki/Treaty_of_Falaise
- G4 Wikipedia, "Vassal and tributary states of the Ottoman Empire". https://en.wikipedia.org/wiki/Vassal_and_tributary_states_of_the_Ottoman_Empire
- G5 Britannica, "Mehmed II: Mehmed's empire". https://www.britannica.com/biography/Mehmed-II-Ottoman-sultan/Mehmeds-empire
- G6 Wikipedia, "Albert of Riga". https://en.wikipedia.org/wiki/Albert_of_Riga
- G7 Britannica, "Delian League". https://www.britannica.com/event/Delian-League
- G8 S. Martin and N. Grube, "Macro-Politics", preliminary paper (1994), Mesoweb. https://www.mesoweb.com/articles/Martin-Grube/Macro-Politics.pdf
- G9 K. Nicholls, "Gaelic Recovery", *Encyclopedia of Irish History and Culture* (via encyclopedia.com). https://www.encyclopedia.com/international/encyclopedias-almanacs-transcripts-and-maps/gaelic-recovery

<a id="basis-expansion"></a>
## 15. Expansion drive (Territory module, spec 03 section 2.5)

Spec 03 asks that each government's expansion tier "cite documented expansion behavior of its model". The tier is the
spec's own default for every government; each row below says what the cited sources document and whether they support
the tier fully or only in part ("partial", labeled). Naval capacity (crossing open water at the ocean rule's naval
cost) is given only where a source documents a fleet or sea-borne settlement of the model. The strength and reach
multipliers of each tier (high 1.25 x 1.25, moderate 1 x 1, low trade-focused 0.9 x 0.9, low consolidating
1.1 x 0.75) are game balance, not historical claims, and so are all terrain costs (spec 03 section 2.1).

Sources S1-S9 are those of each government's own section above, G1-G9 those of section 14. E1-E4 were opened and read
for this section (December 2026). Column "Sources" lists them without the anchor.

| Government | Tier | Naval | Sources | Fit | What the sources document |
|---|---|---|---|---|---|
| military_order_state | High | no | S1, S2, S3 | supported | Conquest of Prussia from 1231-33 and campaigns to Christianize the Prussians |
| sapa_empire | High | no | goals G1, S4 | supported | Pachacuti began the swift, far-ranging expansion of the Inca state (G1); imperial resettlement of communities (S4) |
| sultanate | High | no | goals G5, goals G4 | supported | Mehmed II's campaigns after 1453 (G5); vassal and tributary states (G4). Ottoman fleets existed (Otranto 1480, G5), but naval capacity here comes only from ports (modules 05 and 08): a simplification |
| monarchy | Moderate | no | E1, S4 | supported | Henry II extended Anglo-Norman supremacy in Ireland in 1171 and gained the west of France by conquest, diplomacy and marriage, but took homage in Wales 'without conquest' (E1); knight service of vassals (S4) |
| jarldom | Moderate | yes | S8, goals G2, E2, S2 | supported | Raids (S8); wealth by plunder, tribute and conquest (G2); Norse settlement of Iceland c. 870-930, mostly from Norway (E2); the leidang naval levy (S2) gives naval capacity |
| holy_lordship | Moderate | no | goals G8, S5 | supported | A few Classic Maya states held sway over others (G8, debated); warfare and captives on Late Classic monuments (S5) |
| merchant_republic | Low (trade-focused) | yes | E4, S4, S5 | partial (labeled) | The Stato da Mar: maritime and overseas possessions (islands such as Crete and Corfu) that served Venice's commerce (E4); the Arsenale (S4) and state galley convoys (S5). Partial: Venice also held a mainland domain in northern Italy (E4) |
| polis | Low (trade-focused) | yes | E3, S7, goals G7 | partial (labeled) | Athenian cleruchies on islands and sea routes (Salamis, Andros, Naxos, Samos, Sestos) (E3); Laurion silver paid for 200 triremes (S7). Partial: cleruchies were also 'a regular part of Athenian expansion' in the Delian League (E3, G7) |
| shogunate | Low (consolidating) | no | S5, S7 | supported | Seclusion (sakoku) closed the country (S5); Tokugawa mastery of Japan was domestic (S7) |
| clan_chiefdom | Low (consolidating) | no | goals G9 | partial (labeled) | Gaelic lords rebuilt power in forested regions and frontiers were stable by 1400 (G9). Partial: the 14th-century Gaelic recovery itself retook land (G9) |
| ecclesiastical_principality | Low (consolidating) | no | S1 | partial (labeled) | Prince-bishops held territory from imperial grants and privileges, 'relatively small' even for Mainz; no conquest described (S1). Partial: Albert of Riga (G6) led a conversion campaign in Livonia |
| pharaonic_throne | Low (consolidating) | no | S3 | supported | Old Kingdom: no significant 4th-dynasty sites away from the Memphite area; Nubian campaigns, a settlement at Buhen and expeditions for stone, timber and turquoise (S3) |
| mining_free_town | Low (consolidating) | no | S1, S4 | supported | One royal mining town (S1) under the royal mining law (S4); no founding of other settlements documented in these sources |

Departures, labeled (spec 00 Rule 1):
- **Sultanate** has no naval capacity of its own although Ottoman fleets existed (G5 names the Otranto expedition of
  1480): ports from modules 05 and 08 will carry naval capacity. A simplification.
- **Merchant Republic** and **Polis** are "low (trade-focused)" though both also expanded on land or through their
  leagues (E4 Terraferma; E3 and G7 the Delian League): the tier keeps their sea-borne, port-and-island pattern.
- **Ecclesiastical Principality**: G6 (Albert of Riga) is a counterexample to "consolidating"; the tier follows S1
  (territories from grants, small, no conquest described).
- **Clan Chiefdom**: the Gaelic recovery (G9) retook land before the frontiers settled; the tier follows the settled
  frontiers of c. 1400 onwards.
- **Mining Free Town**: the sources document one royal town and its mining law; that no other settlements were founded
  is an absence of evidence in these sources, not a documented policy.

- E1 Britannica, "Henry II, king of England". https://www.britannica.com/biography/Henry-II-king-of-England
- E2 Britannica, "Iceland: History" (settlement c. 870-930 per Íslendingabók; most settlers from Norway per
  Landnámabók). https://www.britannica.com/place/Iceland/History
- E3 Britannica, "Cleruchy". https://www.britannica.com/topic/cleruchy
- E4 Wikipedia, "Stato da Màr". https://en.wikipedia.org/wiki/Stato_da_M%C3%A0r

<a id="basis-strategies"></a>
## 16. Foreign-policy behaviour: strategy weights (Balance of Power, spec 04 section 3.1)

Spec 04 asks that "each government's weights must cite documented foreign-policy behavior of its model, or be labeled
`UNVERIFIED`", naming two examples: Venice's preference for commerce and hired armies, and the Teutonic Order's
crusading expansion. A strategy's weight for a government (`strategy_weights/<government>.json`) is a claim that the
model behaved that way toward stronger, weaker or threatening neighbours. The scale is section 14's:

- **2.0**: a cited source documents it as a main behaviour of the model.
- **1.5**: a cited source documents it once, in part, or the reading is debated (labeled).
- **0.5**: a cited source documents that the model avoided it (none used so far).
- **1 (not listed)**: nothing documented in the sources read; the strategy is neutral for that government. This is
  not a claim that the model never acted so.

What the strategies mean is spec 04 section 3: Balance (alliances against the threat, arming; a weak faction seeks a
protector), Bandwagon (aligning with the threat: tribute, vassalage, favourable trade), Buck-pass (letting a third
party face the threat), Opportunist (striking a weakening or distracted neighbour), Hegemonic (using superiority to
demand submission or tribute), Seclusion (ignoring the threat unless adjacent, fortifying), Accommodate (good relations
with a strong but non-hostile power). Matching an event to a strategy is a reading of the source, not the source's own
words; each row says what the source documents. The fit to the situation, the trait multipliers and the hysteresis are
game balance (docs/power/design.md section 12), not historical claims.

Sources S1-S9 are those of each government's own section, G1-G9 those of section 14. B1-B18 were opened and read for
this section (December 2026). Every event below falls within the model's period of that government's section.

| Government | Strategy | Weight | Basis | What the sources document |
|---|---|---|---|---|
| monarchy | hegemonic | 2.0 | goals G3, B8 | William the Lion became Henry II's liegeman for Scotland, 1174 (G3); by the Treaty of Windsor (1175) the Irish high king Rory O'Connor "accepted Henry as his overlord", kept only Connaught and collected tribute from the other Irish kings (B8) |
| monarchy | balance | 1.5 | B9 | Bouvines, 1214: "an international coalition of the Holy Roman emperor Otto IV, King John of England, and the French vassals" (Flanders, Boulogne) against Philip II (B9). Partial (labeled): John organised it "in order to reclaim lands lost" to Philip, so it was also a war of recovery |
| jarldom | opportunist | 2.0 | S7, goals G2, B15 | Raids made to take captives (S7); wealth "by plunder, tribute, and conquest" (G2); Danegeld, paid in England from 991 to 1016 "to buy off Danish invaders" (B15; labeled: Danish, not Norwegian, raiders) |
| jarldom | bandwagon | 1.5 | B7 | Haakon Sigurdsson, earl of Lade, overthrew his father's murderer "with the aid of Harald Bluetooth" and supported the Danish king against Emperor Otto II in 974 (B7). Partial: he later revolted against Bluetooth's attempt to Christianize Norway (B7) |
| jarldom | accommodate | 1.5 | goals G2, S8 | "Skilled and successful traders" with trading centres (G2); a raiding crew calls a truce and trades with its former victims (S8, labeled: popular-history retelling of a saga) |
| shogunate | seclusion | 2.0 | S5 | Seclusion (later called sakoku): foreign trade only with the Chinese and the Dutch (S5) |
| shogunate | accommodate | 1.5 | S5 | The same policy kept trade with the Chinese and the Dutch (S5). Partial: limited to two partners |
| shogunate | bandwagon | 1.5 | B4 | Treaty of Kanagawa, 31 March 1854: signed "as a result of pressure" from Perry's warships; "aware that none of their armaments was a match", the Japanese admitted U.S. ships to Shimoda and Hakodate (B4). Partial: once, at the end of the period |
| pharaonic_throne | opportunist | 1.5 | S3, S6, B14 | The Palermo Stone records a campaign to Lower Nubia under Snefru (S3); captives from the Nubian and Libyan campaigns (S6); "depictions of Egyptian military campaigns" on royal cult temple walls (B14). Partial: whether the targets were weakening is not stated |
| pharaonic_throne | accommodate | 1.5 | B14 | Objects naming several Old Kingdom kings found at Byblos; imports "mainly cedar wood"; "an expedition under Sahure to Punt" (B14) |
| sapa_empire | hegemonic | 2.0 | B6, goals G1 | Pachacuti began the swift, far-ranging expansion (G1); under Topa Inca on the southern coast "most valleys submitted peacefully or put up only minimal resistance" (B6) |
| sapa_empire | opportunist | 1.5 | B6 | Each valley "was attacked separately"; the Colla forts "fell one by one" (B6). Partial (labeled): divide and conquer, not a documented choice of distracted targets |
| polis | balance | 2.0 | goals G7 | The Delian League, founded 478 BCE, to "protect themselves from Achaemenian Persia" (G7) |
| polis | hegemonic | 2.0 | goals G7 | The league "became an acknowledged Athenian empire"; Naxos "was reduced and subjugated" when it tried to leave; "a Thasian revolt was crushed in 463" (G7) |
| polis | opportunist | 1.5 | B12 | The Sicilian expedition, 415 BCE, hoped for "dominance over Sicily as a whole" and resources for the war with Sparta (B12). Partial: it ended in disaster (B12) |
| merchant_republic | accommodate | 2.0 | S5, B3 | State galley convoys leased to merchants (S5); in 1479 Venice "again received the right to trade freely and without taxation in the Ottoman Empire" (B3) |
| merchant_republic | balance | 1.5 | B2, B1 | Venice joined the Holy League of 1495 against Charles VIII, "formed for the purpose of protecting Italy from threatened French domination" (B2); it fought its wars with hired condottieri such as Carmagnola, who "conducted the wars of Venice" until 1432 (B1) |
| merchant_republic | bandwagon | 1.5 | B3 | The 1479 peace with the Ottomans: Venice gave up Scutari, Lemnos and Mani and paid 100,000 ducats, and its trade rights came "against an annual payment of 10,000 ducats" (B3). Partial: imposed after a lost war |
| clan_chiefdom | balance | 1.5 | B10 | Domhnall Ó Néill "encouraged" Edward Bruce's invasion of 1315; Gaelic lords granted him lordship; Ó Néill's 1317 Remonstrance: "We call to our help and assistance Edward Bruce" against the English (B10). Partial: one episode |
| clan_chiefdom | bandwagon | 1.5 | B11 | Surrender and regrant (from 1540): lords handed their lands to Henry VIII and took them back with English titles; by 1547 forty important Gaelic and Anglo-Irish lords had submitted (B11) |
| clan_chiefdom | opportunist | 1.5 | S4 | The cattle raid was a social institution (S4) |
| holy_lordship | hegemonic | 1.5 | goals G8 | Calakmul's affiliates: "many, if not all, were its effective vassals" (G8, labeled: preliminary paper, debated readings) |
| holy_lordship | bandwagon | 1.5 | goals G8 | A Naranjo ruler "appears to have been the y-ahaw [subordinate] of the Calakmul king"; Dos Pilas' ruler likewise (G8, labeled as above) |
| holy_lordship | balance | 1.5 | goals G8 | "Calakmul had developed a strategy of surrounding Tikal with hostile states that constituted its allies"; members of a sphere "shared the same antagonisms as their partners" (G8, labeled as above) |
| holy_lordship | opportunist | 1.5 | S5 | Warfare and captives a common theme on Late Classic monuments (S5) |
| ecclesiastical_principality | balance | 1.5 | B13 | The Swabian League (1488) for "the keeping of the imperial peace" and "curbing the expansionist Bavarian dukes": the archbishops of Mainz and Trier were founding members, the prince-bishop of Augsburg joined, Bamberg and Eichstätt "were admitted" in 1512, Würzburg in 1523 (B13). Partial: Mainz and Trier were electoral archbishoprics |
| military_order_state | opportunist | 2.0 | B16, S3 | Danzig, 1308: called in against Brandenburg, the knights "took it as their own" and then seized all of Pomerelia (B16); the Prussian crusade (S3) |
| military_order_state | hegemonic | 1.5 | S1, S2 | Conquest of Prussia from 1231-33 (S1, S2). Partial (labeled): conquest and conversion, not demands for tribute |
| sultanate | hegemonic | 2.0 | goals G4 | Vassal and tributary states: Wallachia, Moldavia, the Crimean Khanate (G4) |
| sultanate | opportunist | 2.0 | goals G5 | Mehmed II's campaigns after 1453 in the Balkans, Anatolia, the Crimea and at Otranto (G5) |
| sultanate | balance | 1.5 | B5 | The Franco-Ottoman alliance of 1536 between Francis I and Suleiman I, "an opportunity for both rulers to fight against the hegemony of the House of Habsburg" (B5) |
| sultanate | accommodate | 1.5 | B5, B3 | The 1536 capitulations were made "on the model of previous Ottoman commercial treaties with Venice and Genoa" (B5); Venice's trade rights of 1479 (B3) |

- **Mining Free Town: `UNVERIFIED`, every weight 1.** The sources read document a royal mining town whose mint "largely
  created the power and greatness of the medieval kings of Bohemia", taken by the Hussites, retaken by Sigismund and
  burned in 1421-24 (B18), but no foreign policy of the town's own. Its traits decide (`strategy_weights/
  mining_free_town.json` carries the note).
- **Buck-pass: no government.** Spec 04 names "Isolationist governments" as its typical driver; no source read here
  documents a model letting a third party face a threat, so no weight is above 1 and only the Isolationist trait
  raises it (design 12.3). The label itself is the spec's `UNVERIFIED` one, traced at second hand (ground-truth
  section 3, risk R-P7).
- **Military Order State, bandwagon kept at 1.** After the Thirteen Years' War the Order's remaining land "remained
  with the Teutonic Order as a fief of the Polish Crown" and each Grand Master swore allegiance to the Polish king
  (B17, 1466). That was imposed by defeat, not chosen, so it is not counted as bandwagoning.
- **Shogunate**: no source read documents a ban on going abroad or on foreign war, so Opportunist and Hegemonic are
  not lowered to 0.5 although Seclusion is its main weight.

**Sources**
- B1 Britannica, "Condottiere". https://www.britannica.com/topic/condottiere
- B2 Britannica, "Holy League (European alliance, 1495)". https://www.britannica.com/topic/Holy-League-European-alliance-1495
- B3 Wikipedia, "Treaty of Constantinople (1479)" (cites Setton 1978, p. 328; Babinger 1992, p. 369). https://en.wikipedia.org/wiki/Treaty_of_Constantinople_(1479)
- B4 Britannica, "Treaty of Kanagawa". https://www.britannica.com/event/Treaty-of-Kanagawa
- B5 Wikipedia, "Franco-Ottoman alliance" (cites Miller, p. 2; a source abbreviated "Shaw97"). https://en.wikipedia.org/wiki/Franco-Ottoman_alliance
- B6 Britannica, "Pre-Columbian civilizations: Topa Inca Yupanqui". https://www.britannica.com/topic/pre-Columbian-civilizations/Topa-Inca-Yupanqui
- B7 Britannica, "Haakon Sigurdsson". https://www.britannica.com/biography/Haakon-Sigurdsson
- B8 Britannica, "Treaty of Windsor" (1175). https://www.britannica.com/topic/Treaty-of-Windsor
- B9 Britannica, "Battle of Bouvines". https://www.britannica.com/event/Battle-of-Bouvines-1214
- B10 Medieval History Research Centre, Trinity College Dublin, "Bruce Invasion 1315/2015" (exhibition panels, quoting
  the annals and the 1317 Remonstrance). https://www.tcd.ie/medieval-history/assets/pdf/bruceinvasion.pdf
- B11 M. A. Brennan, "Surrender and Regrant", *Encyclopedia of Irish History and Culture* (via Encyclopedia.com). https://www.encyclopedia.com/international/encyclopedias-almanacs-transcripts-and-maps/surrender-and-regrant
- B12 Britannica, "Sicilian Expedition". https://www.britannica.com/topic/Sicilian-Expedition
- B13 Wikipedia, "Swabian League" (cites A. B. Gough, 1911 Britannica; C. W. Close 2013). https://en.wikipedia.org/wiki/Swabian_League
- B14 UCL Digital Egypt, "Foreign relations: Old Kingdom". https://www.ucl.ac.uk/museums-static/digitalegypt/foreignrelations/oldkingdom.html
- B15 Britannica, "Danegeld". https://www.britannica.com/topic/Danegeld
- B16 Wikipedia, "Teutonic takeover of Danzig (Gdańsk)" (cites M. Bogucka 1995; E. Cieślak and C. Biernat, *History of Gdańsk*, 1995). https://en.wikipedia.org/wiki/Teutonic_takeover_of_Danzig_(Gda%C5%84sk)
- B17 Wikipedia, "Second Peace of Thorn (1466)" (cites Friedrich 2011, pp. 19-20; Magocsi 2018, p. 31; Górski 1949). https://en.wikipedia.org/wiki/Second_Peace_of_Thorn_(1466)
- B18 *The Columbia Encyclopedia*, 6th ed., "Kutná Hora" (via Encyclopedia.com). https://www.encyclopedia.com/reference/encyclopedias-almanacs-transcripts-and-maps/kutna-hora

### Balancing a runaway leader (D-P40)

Scott decided on 2026-12-07 that a faction far ahead of all others draws Balance from the factions that know it, even
when it is distant and peaceful (D-P40; docs/power/design.md section 12.6). The rule carries no government weight and
claims nothing about any one model. B19 and B20 were opened and read for this subsection (2026-12-07). Matching a
source to a rule is a reading of the source, not the source's own words.

| Game rule (design 12.6, 13.3) | Sources | Fit | What the sources document |
|---|---|---|---|
| Balance against the strongest faction as such, also by a faction far from it, through defensive treaties among the balancers | B19 | partial (labeled) | Crowe's memorandum on British relations with France and Germany: "The only check on the abuse of political predominance derived from such a position" ... "combination of several countries forming leagues of defence." ... "The equilibrium established by such a grouping of forces is technically known as the balance of power" ... "it has become almost an historical truism to identify England's secular policy with the maintenance of this balance" ... "opposed to the political dictatorship of the strongest single, State or group at a given time." (B19). It supports balancing against the strongest power as such, by a distant (insular) power, through leagues of defence. Partial: one memorandum, about one state's policy, 1907 |
| Keeping a balance of power as an explicit aim | B20 | partial (labeled) | Article 2 of the Hispano-British peace of 13 July 1713 "literally stipulated that peace in Europe could only be sustained if the balance of power were preserved." (B20). It supports the balance of power as an explicit aim in treaty practice. Partial: one treaty clause, read through a blog article, not the treaty text |

Contrast: the module's threat rule follows Walt's balance of threat (docs/power/ground-truth.md section 3): states
balance against threats (power, geographic proximity, offensive capability and perceived intentions), not against
power alone. The runaway-leader rule departs from that on purpose. It is a simplification chosen for game play (Scott's
decision), not a claim that states balanced by power alone.

Game balance, not history (`UNVERIFIED` as history; spec 00 Rule 1):
- **The thresholds**: a leader counts from 1.5 times the next strongest faction the observer knows, with the full pull
  from 2.5 times. Neither source gives a ratio.
- **A third faction**: the observer must know a faction besides the leader. A game rule.
- **The one-tier relief**: a defensive pact or alliance between two factions balancing the same target needs one
  standing tier less (design 13.3). A reading of spec 04 section 4 and game balance; the fragments quoted from B19 say
  nothing about how readily such leagues were made.

**Sources**
- B19 Eyre Crowe, "Memorandum on the Present State of British Relations with France and Germany", 1 January 1907
  (Wikisource; date from GHDI). https://en.wikisource.org/wiki/Memorandum_on_the_Present_State_of_British_Relations_with_France_and_Germany ;
  https://germanhistorydocs.org/en/wilhelmine-germany-and-the-first-world-war-1890-1918/perceptions-of-german-foreign-policy-in-england-january-1-1907
- B20 Randall Lesaffer, "The peace of Utrecht and the balance of power", OUP blog, 10 November 2014. https://blog.oup.com/2014/11/utrecht-peace-treaty-balance-power-europe/

<a id="basis-submission"></a>
## 17. Tribute and vassal treaties (Balance of Power, spec 04 Phase 3c)

Spec 04 names "tribute, vassal treaty" under Bandwagon and "vassalage or tribute" under Hegemonic (section 16 above).
Phase 3c builds them as two treaties of submission, the tribute treaty and the vassal treaty (docs/power/design.md
section 14). Unlike the strategy weights they carry no government weight and claim nothing about any one model: any
faction may pay tribute or become a vassal. This section says which of their rules match documented history and which
are game. Matching an event to a rule is a reading of the source, not the source's own words.

No new source was opened for this section. It uses goals G3, G4, G7 and G8 (section 14) and B3, B8, B15 and B17
(section 16), only for what those sections already quote, plus three quotes from G3, which was opened again and read
for this section (December 2026).

| Game rule (design 14) | Sources | Fit | What the sources document |
|---|---|---|---|
| A submission the weaker side cannot refuse: the loser of a war, or a far weaker faction facing an ultimatum, takes a vassal treaty with the winner as lord (14.4) | goals G3, B17 | supported | 1174: "Left with little choice, William agreed to the Treaty" (G3) and became Henry II's liegeman for Scotland (G3, section 14); after the Thirteen Years' War the Teutonic Order's remaining land "remained with the Teutonic Order as a fief of the Polish Crown" (B17, 1466) |
| One lord over several subordinate rulers (14.4) | goals G4, goals G8, B8 | partial (labeled) | Vassal and tributary states of the Ottoman Empire: Wallachia, Moldavia, the Crimean Khanate (G4); Calakmul's affiliates: "many, if not all, were its effective vassals" (G8, labeled: preliminary paper, debated readings); the Irish high king Rory O'Connor "accepted Henry as his overlord" (B8, 1175). Partial: the cap of 4 vassals is game balance |
| The weaker side pays the stronger at intervals: tribute (14.3), offered by a faction that bandwagons (14.2) | B15, B3 | partial (labeled) | Danegeld, paid in England from 991 to 1016 "to buy off Danish invaders" (B15); in 1479 Venice's trade rights in the Ottoman Empire came "against an annual payment of 10,000 ducats" (B3). Partial: the Venetian payment was imposed after a lost war (section 16), and neither source states who was the weaker side by any measure |
| A subordinate that tries to leave meets force: a revolt breaks the treaty, and the lord gains a casus belli (14.3) | goals G7 | partial (labeled) | The Delian League "became an acknowledged Athenian empire"; Naxos "was reduced and subjugated" when it tried to leave; "a Thasian revolt was crushed in 463" (G7). Partial: league members, not sworn vassals (a reading); why they revolted is not stated (see the revolt ratio below) |
| A vassal is freed: the war goal and peace term `release_vassal` (14.4) | goals G3 | partial (labeled) | Richard I's charter of 5 December 1189 "nullified the Treaty of Falaise in its entirety", and William gave Richard "ten thousand marks sterling" (G3, the Quitclaim of Canterbury). Partial: that release was bought from the lord; in the game a third party wins it in war |

Game, not history (no historical claim; spec 00 Rule 1):
- **Who is lord** (D-P32): the side with the higher Balance of Power on the day of signing. No source read gives a rule
  for it; the comparison is a game rule.
- **Every size** (D-P33): tribute 5% of funds, at most 20 emeralds, every 30 days, for 120 days; vassal tribute 10%, at
  most 40, every 30 days; the treaty values (lord +10, payer -8, a bandwagoning payer +24 more). Neither the 10,000
  ducats a year of B3 nor the ten thousand marks of G3 is converted into any game number.
- **4 vassals per lord** (D-P36): game balance.
- **The revolt ratio** (D-P38): an AI vassal revolts once its Balance of Power reaches 0.9 of its lord's. G7 documents
  that Naxos tried to leave and that Thasos revolted, and that Athens subjugated and crushed them; it does not say that
  they revolted because they had grown strong. That revolt follows strength is `UNVERIFIED` as history and is a game
  rule only.
- **Honour**: a vassal that keeps its word (Honor-bound government or Honorable ruler) never revolts. A trait rule of
  the game.
- **What the vassal treaty includes** (D-P34): alliance, open borders, trade agreement, non-aggression, defensive pact
  and tribute. A game bundle; the quotes above do not list a vassal's duties.
- **Players** (D-P37): an AI faction never makes a player's faction its vassal (spec 02's default). A game rule.

Departures, labeled:
- **No vassal chains** (D-P36): B8 documents one. Rory O'Connor accepted Henry as his overlord yet collected tribute
  from the other Irish kings (B8, section 16). The game frees a new vassal's own vassals and tributaries: a
  simplification.
- **No bought release**: the release of 1189 was paid for (G3). Of the ways a vassal goes free in the game (a revolt
  or another broken treaty, a third party's peace term `release_vassal`, fealty to a new lord) none is a purchase.
- **Tribute treaty and vassal treaty**: G4 names vassal and tributary states as two kinds, and the game splits
  submission along those two words. What distinguished the two kinds of Ottoman state is not in the quotes used here:
  `UNVERIFIED`, and no rule rests on it.

<a id="basis-outposts"></a>
## 18. Outposts: forms and walls (Outposts module, spec 05)

Spec 05 asks for government-specific outpost forms ("`UNVERIFIED` until sourced", section 2) and for wall materials
that "follow the culture's documented fortification practice" (section 3.2), each cited here or labeled `UNVERIFIED`
(deliverable 5). A form is a claim that the government's model kept small fortified posts of that kind; a wall
material is a claim about what the model's posts or fortifications were built of. Matching a site to the game's
outpost (a walled post of at most three huts, pushed forward from a parent settlement) is a reading of the source, not
the source's own words; each row says what the source documents.

The five cultures are invented (Government design section 19 calls their raid types "a look and feel choice for
invented cultures"), so a culture has no fortification practice of its own. The wall table reads a culture's practice
as that of the historical models of the governments it hosts (`cultures/<culture>.json` `governments`), led by the
highest weights. That reading is a design choice, labeled below.

Sources S1-S9 are those of each government's own section above, E1-E4 those of section 15. O1-O32 were opened and read
for this section (December 2026). Several are abstracts, summaries or publisher's descriptions of works behind a
paywall; the source list says so. Quotes are copied from the pages read; a quote in another language is given as
written, with this pass's translation labeled.

**Outpost forms**

| Government | Spec form | Form found | Sources | Fit | What the sources document |
|---|---|---|---|---|---|
| military_order_state | Commandery (garrison bonus, chapel) | Convent castle: seat of a commander and a convent, with a chapel; the first posts of timber and earth | S1, O1, O3, O4 | supported (material corrected, see walls) | "The fortresses of Kulm, Thorn, and Marienwerder were erected in 1232"; the conquest began "from the fortress of Nessau on the Vistula" (S1). The first forts "were primarily of a wooden-earthen type" (O1, 2nd-3rd quarter of the 13th century); Unisław was "a timber-and-earth fortress erected on an older Slavic settlement", used to the 1320s "before being replaced by a masonry castle" (O3). A convent castle's main wing "housed the most important convent rooms – a refectory and, most importantly, a chapel" (O1, p. 132); "the residence of a commander and a convent was moved from Zantyr to Malbork" (O1). Commanderies held "anywhere from 10 to 80 members" (O4, the Order as a whole) |
| sapa_empire | Waystation on a royal road (relay, storehouse) | Tambo: an enclosed waystation; frontier fortresses (pukara) as a second form | S1, O5, O6 | supported | Mit'a built and kept roads, waystations and storehouses (S1). "The tambo is simply a lodging place"; "a rectangular enclosure with a door, where travelers spent the night and the troops could sleep"; "Tambos were supplied and constructed to accommodate individual travelers, groups, or llama caravans"; "There were tambo managers, almost like employees" (O5). Forts "along the northern frontier of the Inka Empire" at Pambamarca: "Sections of the bulky, outer walls are more than 3 meters high and are broken in places by formal entranceways"; they "fell in the early 1500s" (O6) |
| jarldom | Fortified ship camp (`UNVERIFIED`) | Longphort: a defended base for warships | O7, O8, O9 | partial (labeled) | In Ireland the Vikings "founded their first permanent settlements, called longphorts, at Dublin and Annagassan, Co. Louth"; "These were defended fortresses where the Vikings could protect their warships and, if necessary, overwinter in Ireland" (O7). The Annals of the Four Masters, in the entry after 839, as quoted by O8: "A fortress (longphort) was erected by the foreigners at Linn-Duachaill"; the bases were "probably originally conceived as temporary bases of operations", and the word "did not even necessarily have any Scandinavian connotations" (O8). Partial: Ireland, from the 840s (the model is Norway and Iceland, 900-1050), and neither O7 nor O8 calls the founders Norwegian. Repton's "D-shaped earthwork on the river bank" (O9, 873) was the Danish Great Army's winter camp in England: not used |
| merchant_republic | Trading post (`UNVERIFIED`) | Corrected: a fortified colonial port of call (Modon, Greek Methoni). The fondaco, a lodging and warehouse in a foreign port, is partial | E4, O10, O11, O12 | corrected; fondaco partial (labeled) | Methoni "flourished as a Venetian possession between the 13th and 15th centuries"; "It was a mandatory stop for products and people travelling between the Eastern Mediterranean and the Black Sea basin"; "described as one of the “main eyes” of Venice (oculi capitales Communis Veneciarum) in the East"; "In 1500, this crucial Venetian colony fell to the Ottomans after a long siege" (O10). "La prima fase veneziana (1207-1500) è il periodo di maggior attività costruttiva" (O11, p. 230; "the first Venetian phase (1207-1500) is the period of greatest building activity", this pass's translation). Fondaco: at Alexandria in 1165 "Each nation has a funduq of its own" (Benjamin of Tudela), and western Christian merchant groups "had colonies and enjoyed rights to funduqs in Alexandria in this period" (O12, chapter summary). Partial: 12th century, before the model, and a right granted by the host city, not a Venetian-built walled post. Stato da Màr possessions served Venice's commerce (E4) |
| shogunate | Checkpoint barrier on roads (`UNVERIFIED`) | Sekisho (barrier station) on a highway | O13, O14, O15, O16, O17 | supported as a checkpoint; a walled outpost is a departure | "an elaborate system of barriers, or sekisho, and travel permits" (O16). Hakone was "placed on the current location in 1619, during an early period of Edo Era"; "One of the main roles of sekisho was to control 'incoming guns and outgoing women'" (O13); it "regulated the flow of people and weapons into and out of Edo" (O14). "Physically, the barrier consisted of a pair of wooden gates on the highway, separated by a distance of 18 meters"; "For most of its existence, the barrier was operated for the shogunate by Odawara Domain" (O15, citing Isomura and Sakai 2012). Castles were limited: "Existing castles could only be repaired with Tokugawa approval, and there was a ban on building new ones" (O17) |
| monarchy | (none named) | Earthwork-and-timber castle (motte or ringwork); a siege castle as an attacking force's base | E1, O18, O19 | partial (labeled) | "These seem to have been siegecastles: the base for an attacking force", "especially perhaps during the Anarchy of the mid-12th century" (O18); motte defences "were strengthened by timber palisades and towers", and mottes were built "as late as the 14th century" (O18). In Ireland, where Henry II extended his supremacy in 1171 (E1): "Many mottes still survive in Ireland today—perhaps as many as 400", but "We must not, however, think of mottes as isolated outposts"; most were "seigneurial caputs, the residences and administrative centres" of lords (O19). Partial: the siege-castle reading comes from the Anarchy, just before the model's period |
| pharaonic_throne | (none named) | Walled colonial settlement at Buhen in Lower Nubia, 4th-5th Dynasty | S3, O20, O21 | supported (form); wall material `UNVERIFIED` | S3 records a settlement at Buhen in the Old Kingdom (section 15). O'Connor's excavation report, as reviewed in O20, places Egyptian settlement from the Fourth Dynasty (about Khephren's reign) into the Fifth; a "colonial settlement" "bounded on one side by a perimeter wall", about 1.24 ha; "Emery's postulated copper factory is not borne out by the evidence" (O20). Material: "This was surrounded by a massive though crude stone wall" (O21, Wikipedia citing B. Yare 2001; labeled, the article warns that its references may be inaccurate) |
| polis | (none named) | Frontier fortress and watchpost in Attica, 4th century BCE | E3, O23, O24, O25 | supported | After 404 BCE the Athenians "instituted a system of territorial defense, based on massive frontier fortresses" (O23, publisher's description of Ober 1985). "most of the present remains of the forts date from the first half of the fourth century B.C." (O24, a footnote citing Wrede). The frontier works include "isolated towers and watchposts, rubble enclosures, a barrier wall (the Dema wall)" (O25, preface). Cleruchies (E3) were settlements of citizens abroad, not forts |
| sultanate | (none named) | Palanka: a palisade fort of timber and earth. Derbend: a guard post on a road or pass | O26, O27 | supported; palanka partial in period (labeled) | On the Hungarian frontier, "palisades, earth and wood fortifications, and palankas", with "no major difference between the building techniques used by the Ottomans and the Hungarians (Habsburgs)"; about 150 fortifications in three counties, in use 1541-1690 (O26). "Derbendler yolların ve ulaşımın güvenliğini sağlamak amacıyla küçük bir kale şeklinde düzenlenmiş karakollardır" (O27; "derbends are guard posts set up as a small castle to keep roads and travel safe", this pass's translation); derbend villages guarded passes in Anatolia and Rumelia in return for tax exemption; the records read date c. 1560-1595 (O27). Partial: the Hungarian frontier begins in 1541, late in the model's 15th-16th century |
| clan_chiefdom | (none named) | None documented as a forward post. The fortified sites found are lords' seats: crannógs and tower houses | O19, O28 | none documented | Crannógs: "Crannogs are artificial islands built in lakes and rivers"; "These artificial islands were then surrounded with wooden palisades, and houses and other outbuildings were located inside"; "This supports the belief that crannogs were the bases of powerful lords"; in use in some areas into the sixteenth century (O28). Tower houses: "many not even built by descendants of the invaders but by Gaelic lords"; "Typically, these are a square tower with a vaulted ground floor and perhaps three upper floors" (O19) |
| holy_lordship | (none named) | None documented as a forward post. Fortified centres and hilltop villages from about 760 CE, a refuge at home | O29, O30 | none documented | Petexbatun region: beginning "at about a.d. 760", "defensive walls of masonry, usually surmounted by wooden palisades"; "small hilltop villages were located in highly defensible positions"; "all major centers were virtually abandoned by the early ninth century" (O29, abstract). Becán's earthwork "was a fortification built at the end of the Preclassic period", built "sometime between a.d. 100 and 200" (O30); colleagues dispute "the nature of the earthworks (not fortifications)" (O30) |
| ecclesiastical_principality | (none named) | None documented | S1, O31 | none documented | The prince-bishop's seat was a castle: "from around 1250 to 1720, the Marienberg was the ruling seat of the Würzburg prince-bishops"; "From 1200 an unusually large castle was built" (O31). A capital, not an outpost; S1 describes territories held from grants, with no conquest (section 15) |
| mining_free_town | (none named) | None documented | O32 | none documented | Only the town's own walls: "Provisional wooden town walls of 1304 were gradually replaced by proper ramparts that had to be extended after some time" (O32, the town's tourism site, labeled). No outlying post at the mines was found |

Since Outposts Phase 5b part 1 the forms in this table are game data in `outpost_forms/<government>.json`, each citing its `basis-outposts O<n>` labels, and a codex in game shows each government's form, fit, sources and note (Outposts design 12.1).

**Wall materials by culture**

| Culture | Governments (culture weight) | Models read | Documented material | Sources | Fit |
|---|---|---|---|---|---|
| valeborn | monarchy 4, ecclesiastical_principality 2, merchant_republic 1 | Angevin England | Earth bank and ditch with timber palisade and towers: "The earthwork defences of mottes and ringworks were strengthened by timber palisades and towers"; ringworks "defined by an outer ditch, the soil from which was used to form a large inner bank"; by the 14th century "increasingly, many castles had been rebuilt in stone" (O18) | O18 | supported: palisade, then stone, matches the spec's upgrade order |
| northfolk | jarldom 4, clan_chiefdom 2, military_order_state 1, monarchy 1 | Norse Dublin; Gaelic Ireland | Dublin: "a large earthen embankment with a wooden palisade on top, which had encircled the town from the tenth century"; a stone town wall came about 1100 (O7). Gaelic crannógs "surrounded with wooden palisades" (O28) | O7, O28 | partial (labeled): Hiberno-Norse Dublin, not Norway or Iceland; the stone stage is after the model's period |
| stonehold | military_order_state 3, mining_free_town 3, clan_chiefdom 1, monarchy 1 | Teutonic Prussia; Kutná Hora | Timber and earth first (O1, O3). Then brick: Malbork is "the most complete and elaborate example of a Gothic brick-built castle complex" (O2); outer walls: "A wall was usually made only of stones, reaching the level of the later prepared parcham terrace" and "The walls above were made of brick" (O1); "An exception was the convent house in Papowo Biskupie, which was built of stone up to the height of the sentry porch" (O1). O4 calls the Order's castles "stout stone fortresses" without naming a material (a popular summary; O1 and O2 are preferred). Kutná Hora: wooden walls of 1304, later ramparts (O32) | O1, O2, O3, O4, O32 | corrected: the spec's "stone curtain walls" for the Military Order becomes brick on a stone footing; timber and earth for the first level |
| sunreach | pharaonic_throne 3, sultanate 2, polis 2, merchant_republic 1 | Old Kingdom Egypt; Classical Athens; Ottoman frontier | Old Kingdom Buhen: a perimeter wall (O20), material not stated there; "massive though crude stone" (O21, labeled). Middle Kingdom Nubian forts were "massive mudbrick constructions" in which "wooden logs were embedded transversely into all outer walls and the main gate" (O22, 12th Dynasty: another period). Attica: "The stone for construction was quarried on the spot from the local gray limestone bedrock"; "Behind this facing, the fill of the wall is rubble mixed with earth and stone chips" (O25, the Dema wall). Ottoman palanka: earth filled between two lines of logs (O26, paraphrased) | O20, O21, O22, O25, O26 | `UNVERIFIED` for the Old Kingdom (no source read names the material reliably); mudbrick is Middle Kingdom, a labeled departure if used |
| jadecourt | shogunate 3, holy_lordship 3, sapa_empire 2 | Tokugawa Japan; Classic Maya; Inca | Sekisho: "a pair of wooden gates on the highway" (O15). Castle masonry: Azuchi's walls of "huge granite stones fitted carefully together without the use of mortar" (O17; Azuchi was built before 1603, labeled). Maya: "defensive walls of masonry, usually surmounted by wooden palisades" (O29). Inca: Quitoloma's walls of "cut-blocks mined from the nearby mountain slope" (O6) | O6, O15, O17, O29 | partial (labeled): three models with no shared practice; masonry with a timber top fits Maya and Inca, wood fits the sekisho |

Since Outposts Phase 5b part 2 the sunreach and jadecourt rows are read per government in game data `wall_styles/<government>.json` for polis (O25), sultanate (O26), shogunate (O15, O17), holy_lordship (O29) and sapa_empire (O6), each citing its `basis-outposts O<n>` labels, while the Pharaonic Throne keeps the generic style because its Old Kingdom wall material is `UNVERIFIED` (O21) (Outposts design 12.2).

Game, not history (no historical claim; spec 00 Rule 1):
- **The cap of 3 huts**, the hub, the wall, gates and towers that do not count, and the build tool's "n of 3": game rules.
  No source read gives a number of buildings for any form above.
- **8 people at most** and the garrison: game balance. O4's "anywhere from 10 to 80 members" for a commandery and O15's
  staff of 20 at Hakone are not converted into any game number.
- **The 2-chunk claim** that does not grow, the founding distances (30 chunks from an own settlement, 12 from a foreign
  one), the per-faction maximum and the charter into a settlement: game rules.
- **Supply and isolation**: the daily fall of morale and defence when cut off, surrender and abandonment are game
  rules. No source read describes how any outpost above was supplied or why it fell.
- **Generic walls**: segment blueprints (straight, corner, gate, tower, slope), the terrain-following planner, gates
  toward roads, towers at corners, palette substitution, the defence rating and wall hit points are game constructs.
  Only the material (and, where a row says so, a palisade stage) is a historical claim.
- **The special buildings and bonuses of spec 05 section 2** (garrison bonus, road connectivity, raid staging, trade
  income, seclusion bonus): game effects. The table above documents the forms only.

Departures, labeled:
- **Military Order walls**: spec 05's "stone curtain walls for a high-medieval Military Order" is **corrected** to
  brick on a stone footing (O1, O2), with timber and earth for the first posts (O1, O3). If the game's "stone wall"
  level is kept for this culture, it is a simplification.
- **Military Order, section 12's row "Commanderies (each settlement a fortified house under a commander) | S1"**: the
  copy of S1 read for this section shows the fortresses (Kulm, Thorn, Marienwerder, Nessau) and land commanders but not
  the words "commandery" or "fortified house". O1 documents the commander's convent castle. Section 12 is not changed
  here; the outpost form cites O1 (flagged for a later pass).
- **Jarldom ship camp**: documented for the Norse in Ireland from the 840s (O7, O8), not for Norway or Iceland in
  900-1050. Using it for the Jarldom moves a practice across place and half a century: a labeled transplant within the
  same Norse world. No source read documents a fortified ship camp in Norway or Iceland: `UNVERIFIED` there.
- **Merchant Republic "trading post"** is **corrected** to a fortified port of call (O10, O11). The fondaco (O12) is
  12th-century evidence and a right in a host city, so a walled Venetian trading post is a simplification.
- **Shogunate**: a sekisho was a pair of wooden gates with buildings at a natural chokepoint (O15), run for the
  shogunate by a domain, while the shogunate banned new castles and limited daimyo to one (O17). An outpost that
  surrounds itself with a wall is a **departure** for this model; the closest documented form is the gate barrier.
  The spec's "seclusion bonus" links the sekisho, which controlled travel inside Japan (O13, O14), to the seclusion
  policy of foreign trade (Shogunate S5): a game link, not a documented one.
- **Monarchy**: O19 warns that Irish mottes were lords' seats, not "isolated outposts". The siege castle as "the base
  for an attacking force" (O18) is the closer fit, and it is dated to the Anarchy, just before the model's period.
- **Pharaonic Throne**: the Old Kingdom wall's material rests on one Wikipedia sentence (O21): `UNVERIFIED`. Mudbrick
  (O22) is documented for Middle Kingdom forts; using it for an Old Kingdom model is a labeled period departure, as
  spec 00 Rule 1 asks.
- **Sultanate**: the palanka evidence is from Ottoman Hungary, 1541-1690 (O26), and the derbend records read from
  c. 1560-1595 (O27): the late end of the model's 15th-16th century.
- **Clan Chiefdom, Holy Lordship, Ecclesiastical Principality, Mining Free Town**: no outpost form was found. If the
  game lets them found outposts, the outpost is a game form with a generic wall, not a historical form; their wall
  materials (palisades for crannógs, masonry with palisades for the Maya, wooden town walls then ramparts for Kutná
  Hora) are documented only for home sites.
- **One wall style per culture**: a culture hosts several governments whose models built differently (sunreach and
  jadecourt above). Keying the wall style to the culture fits only its leading model; keying it to the government, or
  to culture and government, would follow Rule 1 more closely. This is a design question for the Outposts design doc,
  not a historical claim.
- **Upgrade levels** (palisade, then stone wall, then wall with towers): documented in that order only for valeborn
  (O18) and, with brick for stone, for stonehold (O1, O3). For the other cultures the order is a game progression.

**Sources**
- O1 B. Wasik, "Monumental castle architecture in Teutonic Prussia: development and building techniques",
  *Castellologica Bohemica* 19 (Plzeň, 2020) 119-144. https://otik.uk.zcu.cz/bitstream/11025/50502/1/Wasik.pdf
- O2 UNESCO World Heritage Centre, "Castle of the Teutonic Order in Malbork" (property 847). https://whc.unesco.org/en/list/847
- O3 M. Wiewióra, B. Wasik, P. Molewski et al., "The Teutonic crusade in Prussia: reconstruction of a medieval fortified
  settlement complex at Unisław", *Antiquity* 93(369), 2019, 752-771 (abstract read; full text paywalled). https://www.cambridge.org/core/journals/antiquity/article/abs/teutonic-crusade-in-prussia-reconstruction-of-a-medieval-fortified-settlement-complex-at-unislaw/F8EAF1D30DD1D1333D845C9E0FE9718E
- O4 M. Cartwright, "Teutonic Knight", *World History Encyclopedia*, 2018 (popular summary). https://www.worldhistory.org/Teutonic_Knight/
- O5 R. Matos (curator), "Tampus", video transcript, *The Great Inka Road*, Smithsonian National Museum of the American
  Indian. https://americanindian.si.edu/inkaroad/engineering/video/tampus.html
- O6 S. V. Connell, C. Gifford, A. L. González and M. Carpenter, "Hard Times in Ecuador: Inka Troubles at Pambamarca",
  *Antiquity* Project Gallery, issue 295 (the page shows no year). https://antiquity.ac.uk/projgall/connell295
- O7 T. Barry, "Norse Settlement", *Encyclopedia of Irish History and Culture* (via Encyclopedia.com). https://www.encyclopedia.com/international/encyclopedias-almanacs-transcripts-and-maps/norse-settlement
- O8 M. Gibbons, "The longphort phenomenon in Early Christian and Viking Ireland", *History Ireland* (quoting the Annals
  of the Four Masters). https://historyireland.com/?p=5268
- O9 M. Biddle and B. Kjølbye-Biddle, "Repton and the Vikings", *Antiquity* 66(250), 1992, 36-51 (abstract read). https://www.cambridge.org/core/journals/antiquity/article/repton-and-the-vikings/DC80AB76482F1DB41A071C6A310C8CF0
- O10 Hellenic Ministry of Culture, Castle Network (castleroute.culture.gov.gr; photographs credited to the Ephorate of
  Antiquities of Messenia), "Methoni". https://castleroute.culture.gov.gr/en/methoni/
- O11 A. Nanetti, "Le fortificazioni di Modone", in *Venezia e il Peloponneso, 992-1718*, Studi di storia 16 (Edizioni
  Ca' Foscari), 227-234 (in Italian; the copy read shows no year). https://edizionicafoscari.it/media/pdf/books/978-88-6969-545-2/978-88-6969-545-2-ch-12.pdf
- O12 O. R. Constable, "Colonies before colonialism: western Christian trade and the evolution of the *fondaco*",
  ch. 4 of *Housing the Stranger in the Mediterranean World* (Cambridge UP, 2004), 107-157 (chapter summary read). https://www.cambridge.org/core/product/identifier/CBO9780511496264A012/type/BOOK_PART
- O13 Hakone Town Board of Education, "Hakone Sekisho" (English page). https://hakonesekisyo.jp/english
- O14 "Hakone and Old Tokaido Highway Travel", multilingual commentary text hosted by Japan's Ministry of Land,
  Infrastructure, Transport and Tourism (the page names no author). https://www.mlit.go.jp/tagengo-db/common/001561576.pdf
- O15 Wikipedia, "Hakone Barrier" (the sentences used cite Isomura and Sakai, *National Historic Site Encyclopedia*,
  2012). https://en.wikipedia.org/wiki/Hakone_Barrier
- O16 Reischauer Institute of Japanese Studies, Harvard University, page for C. N. Vaporis, *Breaking Barriers: Travel
  and the State in Early Modern Japan* (Council on East Asian Studies, Harvard University, 1994; the page lists May
  1995). https://rijs.fas.harvard.edu/ja/node/911
- O17 G. Squires, "Japanese Castles", *World History Encyclopedia*, 2022. https://www.worldhistory.org/article/2112/japanese-castles/
- O18 Historic England, *Earthwork and Timber Castles: Introductions to Heritage Assets* (2018). https://historicengland.org.uk/images-books/publications/iha-earthwork-castles/heag202-earthwork-and-timber-castles
- O19 L. Simpson and S. Duffy, "Ireland's 'Norman' castles", *History Ireland*. https://historyireland.com/?p=29268
- O20 C. Knoblauch, review of D. O'Connor, *The Old Kingdom Town at Buhen* (EES Excavation Memoir 106, 2014), *American
  Journal of Archaeology* 120.4 (October 2016). https://ajaonline.org/?p=4716
- O21 Wikipedia, "Buhen" (the Old Kingdom wall sentence cites B. Yare 2001; the article carries a warning that its
  references may be inaccurate). https://en.wikipedia.org/wiki/Buhen
- O22 C. Näser, "Shalfak: a Middle Kingdom fortress in Lake Nubia", *Egyptian Archaeology* 52 (2018). https://discovery.ucl.ac.uk/10138322/1/N%C3%A4ser_A%20Middle%20Kingdom%20fortress_EA%2052_2018.pdf
- O23 National Humanities Center, record of J. Ober, *Fortress Attica: Defense of the Athenian Land Frontier, 404-322
  B.C.* (Brill, 1985), with the publisher's description. https://nationalhumanitiescenter.org/?p=54747
- O24 J. H. Kent, "A Garrison Inscription from Rhamnous", *Hesperia* (volume and year not shown in the copy read). https://www.ascsa.edu.gr/uploads/media/hesperia/146665.pdf
- O25 M. H. Munn, *The Defense of Attica: The Dema Wall and the Boiotian War of 378-375 B.C.* (University of California
  Press, 1993), UC Press e-book. https://publishing.cdlib.org/ucpressebooks/public/book/the-defense-of-attica-the-dema-wall-and-the-boiotian-war-of-378-375-b-c.html
- O26 A. Vadas and P. Szabó, "Not Seeing the Forest for the Trees? Ottoman-Hungarian Wars and Forest Resources",
  *Hungarian Historical Review* 7(3), 2018. https://hunghist.org/83-articles/517-2018-3-vadas
- O27 A. G. Özcan, "XVI. Yüzyılın İkinci Yarısında Osmanlı Devleti'nde Vergi Muâfiyeti: Derbendçilik" ("Tax Exemption
  in the Ottoman State in the Second Half of the XVI. Century: The Derbend Organization"), *Akademik Bakış* 11(22),
  2018, 305-322 (in Turkish, English abstract). https://dergipark.org.tr/en/download/article-file/495882
- O28 J. W. Boyle, "Raths, Crannogs, and Cashels", *Ancient Europe 8000 B.C.-A.D. 1000: Encyclopedia of the Barbarian
  World* (via Encyclopedia.com). https://encyclopedia.com/humanities/encyclopedias-almanacs-transcripts-and-maps/raths-crannogs-and-cashels
- O29 A. A. Demarest, M. O'Mansky, C. Wolley et al., "Classic Maya defensive systems and warfare in the Petexbatun
  region", *Ancient Mesoamerica* 8(2), 1997, 229-253 (abstract read). https://www.cambridge.org/core/journals/ancient-mesoamerica/article/abs/classic-maya-defensive-systems-and-warfare-in-the-petexbatun-region-archaeological-evidence-and-interpretations/40E9CECD7C0850E99C78FACB98E396B1
- O30 D. Webster and J. W. Ball, "Rehabilitating Becán", *Ancient Mesoamerica* 32(3), 2021, 371-395. https://www.cambridge.org/core/journals/ancient-mesoamerica/article/rehabilitating-becan/3DC9948ECF7AF5244C993E9240D68AE8
- O31 Bavarian Palace Administration, "Marienberg Fortress – Würzburg". https://schloesser.bayern.de/englisch/palace/objects/wu_fest.htm
- O32 Destinace Kutná Hora (the town's tourism site), "History of the town". https://destinace.kutnahora.cz/d/historie-mesta?lang=2

<a id="basis-economy"></a>
## 19. Exchange modes (Emerald Economy, spec 06)

Spec 06 section 3 says each government's internal economy "follows its historical model" (Rule 1). A row below claims
that the model, in its period, worked that way: whether it struck coin, how it paid workers, in what form it took
taxes, whether it kept state storehouses, whether it regulated prices, and whether its people traded abroad. Matching
a documented practice to a game rule is a reading of the source, not the source's own words.

Sources X1-X79 were opened and read for this section (December 2026); only those cited are listed. Several are
abstracts, museum pages or a database record; the source list says so. Quotes are copied from the pages read; a quote
in another language is given as written, with this pass's translation in brackets. Sources of the governments' own
sections above are cited as "<Gov> S<n>" (for example "Sapa S1").

Game, not history (no historical claim; spec 00 Rule 1):
- **Emeralds** stand in for silver, gold and copper coin, rice, grain, linen, cattle, cloth, cacao and weighed silver:
  a labeled departure (spec 06 section 2.4: "Minecraft has no silver").
- **Every number** is game balance: wages, tax rates, rations, reserves, valuation tables, price floors and ceilings.
  No historical figure quoted below is converted into a game number.
- **The price formula** (demand over supply, spec 06 section 4) is game balance. Where a model had a documented rule
  (bread priced to grain, a fixed bread price, a price ceiling), the game may model its shape, not its numbers.
- **The coin share by settlement tier** in mixed modes is a game weight. The sources show town and country differing;
  none gives a share.
- **The Mint converts ore into emeralds**: a game rule. Historical mints struck coin under a ruler's or state's
  control; none turned ore into coin by itself.
- **Storehouse adequacy as happiness**, issue by need and rank, and the reform transition: game rules.

People are never units of value (Rule 1). In the early Irish law tracts, "Cumal is the word for a female slave in Old
Irish, but it came to mean a unit of currency" (X62). It must never be a game unit, price or label. Classic Maya
scenes show captives presented beside tribute bundles (X68); in game, captives never appear as tribute or goods.
Thralls (Jarldom S7) are never priced.

**Modes by government**

| Government | Game mode | Spec 06 proposed (spec status) | Status | Sources |
|---|---|---|---|---|
| sapa_empire | Redistribution | State redistribution (Verified) | **Confirmed**: "Incan society had no common form of currency and no markets" (Sapa S1). **Corrected**: the spec's source academia.edu 885136 is La Lone, 1982 (X1), not Earle. **Labeled simplification**: "market trade and full-time traders were characteristic on the northern periphery of Tawantinsuyu" (X1); left out | Sapa S1; X1, X3, X5 |
| pharaonic_throne | Rations, plus local barter of surplus | Rations (rations verified; barter `UNVERIFIED`) | **Corrected**: barter now **Confirmed** for the Old Kingdom. 5th Dynasty Saqqara scenes, where "slippers are traded for grain" (X7); "Even if a 'market economy' did not exist as such in Old Kingdom Egypt, the marketplace surely did." (X7). Memphite area only | Pharaonic S1, S3, S4; X6-X9 |
| polis | Coin market | Coin market (mine funding verified; details `UNVERIFIED`) | **Confirmed**: own coin, coin wages, agora markets, price rules (tables below) | Polis S4, S6, S7; X13, X15, X16 |
| mining_free_town | Coin market | Coin market (mint verified; wages `UNVERIFIED`) | **Confirmed**: central mint and compulsory groschen from 1300; wage labour. Wages *in coin* is an inference (labeled) | Mining Free Town S1, S2, S5; X17-X19, X21 |
| merchant_republic | Coin market, plus a state grain office | Coin market (`UNVERIFIED`) | **Confirmed**; **extended** with the Rialto granary and its price policy (X36) | Merchant Republic S4, S5; X34, X36, X38, X39 |
| monarchy | Mixed: towns coin; countryside money rents plus some dues in kind | Mixed (`UNVERIFIED`): labour and in-kind dues on estates | **Confirmed**: penny, royal mints, licensed markets, assize, farm wages in kind and cash. **Corrected**: labour dues small by 1300 (X45). Rural dues *in kind* are not quoted in the sources read: `UNVERIFIED` | Monarchy S4, S5, S6; X40-X46 |
| jarldom | Barter with weighed silver; emeralds count by value, not as coin | Barter and weighed silver (`UNVERIFIED`) | **Confirmed**: "During the Viking Age there was a weight economy; all payments were made with weighed silver." (X47); "cattle and clothing could be used as payment" (X47). **Extended**: commodity money (X52, X53) | Jarldom S7, S8; X47-X50, X52-X55 |
| clan_chiefdom | Barter (cattle wealth; no cattle unit of account) | Barter and cattle wealth, "cattle as the unit of value" (`UNVERIFIED`) | **Confirmed**: "In most other Gaelic areas trading in cattle was still the norm for economic transactions." (X60); no Gaelic coinage (X56, X57). **Corrected**: a cattle unit is early-law evidence (X61). **Debated**: coin in war finance (X58 against X56) | Clan Chiefdom S4; X56-X62 |
| holy_lordship | Barter at marketplaces without coin, plus tribute in kind | Barter and tribute (`UNVERIFIED`) | **Corrected**: "we have established the presence of a marketplace at Chunchucmil" (X65). The Calakmul murals show goods changing hands (X63); a market reading is disputed (X64). Tribute **Confirmed** (X67, X68) | Holy Lordship S4; X63-X68 |
| shogunate | Mixed: rice in the countryside, coin in towns | Mixed (`UNVERIFIED`) | **Confirmed**: nengu rice "換金されて" [converted to cash] at Osaka and other hubs; "都市で生活する人々にとって、貨幣は必要不可欠なものであった" [for city dwellers money was indispensable] (X29) | Shogunate S2, S5; X28-X30, X32, X33 |
| ecclesiastical_principality | Mixed: towns coin, tithes in kind | Mixed (`UNVERIFIED`) | **Confirmed**: minting right, tithes in money or produce, pay in coin and grain, granaries, price caps | Ecclesiastical S1, S3; X69-X73 |
| military_order_state | Mixed: coin plus estate dues in coin and kind | Mixed (`UNVERIFIED`) | **Confirmed**; **extended**: the Order fixed wage rates (X77) and traded abroad itself (X76) | Military Order S1; X69, X74, X76-X79 |
| sultanate | Mixed: towns coin, countryside in kind | Coin market (jizya verified; coin market `UNVERIFIED`) | **Corrected** to mixed: agricultural taxes were "collected locally and mostly in kind within the prebendal timar system" (X25). Jizya *in coin* not checked: `UNVERIFIED` | Sultanate S2, S4, S5, S6; X23, X25, X26 |

**Mint: who may strike coin**

Spec 06 section 2.4 allows a Mint for "any government whose model minted coin". Mint is yes only where a source shows
the model's own authority striking coin in the model's period.

| Government | Mint | Coin and evidence | Period | Sources |
|---|---|---|---|---|
| sapa_empire | no | no currency (Sapa S1) | - | Sapa S1 |
| pharaonic_throne | no | "Coins were imported and produced in the Late Period" | none in the Old Kingdom | X6 |
| polis | yes | silver "owl" tetradrachm of Laurion silver; "Athenian silver coins played the role of an international currency" | 5th and part of 4th c. BCE | X16; Polis S7 |
| mining_free_town | yes | Prague groschen, Italian Court: "Als neue, zentrale Münzstätte des Landes wurde Kuttenberg (Kutna Hora) eingerichtet." [Kutná Hora became the land's new central mint.] | from 1300 | X17, X19; Mining Free Town S1, S2 |
| merchant_republic | yes | silver grosso (end of 12th c.); "il ducato d'oro, introdotto nel 1284 su modello del fiorino di Firenze" [the gold ducat, introduced in 1284 on the Florentine florin's model] | 1284 on for the ducat | X34 |
| monarchy | yes | "The silver penny was the only coin minted in the recoinages before 1279"; kings held "an enforceable monopoly over mint activity" | before 1279 | X41, X42 |
| jarldom | no (default) | Olav Tryggvason "started issuing silver pennies in his own name" after 995; such coins before about 1050 are "extremely rare". Iceland paid in silver, then commodities (X53) | Norway c. 995; breakthrough in the 1050s-1060s, after the period | X48, X49, X53 |
| clan_chiefdom | no | "virtually no coins minted during the century and a half 1310 to 1460"; "'O'Reilly's Money'" was forgery | 1250-1600 | X56, X57 |
| holy_lordship | no | no coinage; cacao and cloth "took on monetary functions" (argued) | 250-900 CE | X66 |
| shogunate | yes | gold (kobanza, later kinza), silver (ginza), copper Kan'ei tsūhō (zeniza), which "was minted in 1636 to ensure a stable supply". The mints were licensed guilds; one Mint in game (labeled) | from Ieyasu; copper 1636 | X28 |
| ecclesiastical_principality | yes | bishops' pfennigs: almost all sees "in den Besitz des Münzrechts gelangt, das die meisten auch ausgeübt haben" [gained the minting right, which most exercised]. Gold gulden only for the archbishop-electors of Cologne, Mainz and Trier | 13th-16th c.; gulden union from 1386 | X69; Ecclesiastical S1 |
| military_order_state | yes | Kulm pfennig: "the currency, specifically that of Kulm should be valid all over the country"; schilling, which "galt 12 Pfennige" [was worth 12 pfennigs] | 1233; schilling from 1380 | X74, X69 |
| sultanate | yes | silver akçe, "the almost exclusive means of exchange" in the Balkans and Asia Minor; gold sultani first minted in Constantinople "in 1478" | 15th-16th c. | X23 |

**Wages, taxes, storehouses, price rules and trade abroad**

Each cell gives the game's choice, then its status. "None found" means the sources read show none: `UNVERIFIED`, not
a documented absence.

| Government | Wages | Tax form | Storehouse | Price rules | Citizens trade abroad | Sources |
|---|---|---|---|---|---|---|
| sapa_empire | None, fed during mit'a. **Confirmed**: "by feeding all workers on corvée and by providing maize beer" (X5) | Labour. **Confirmed**: "people owed only labor time to the state, nothing in kind" (X5) | Yes, qollqa. **Confirmed** (Sapa S1, X5) | None. **Confirmed** (no market) | No, state to state only. **Labeled departure**: "Inca economic development downplayed interregional trade" (X3); no source read describes trade with foreign states | Sapa S1; X3, X5 |
| pharaonic_throne | Rations. **Confirmed**: "a staple diet of bread and beer were disbursed as rations in royal labor projects" (X8) | Kind and labour. **Confirmed**: "rents and taxes were paid in produce and by labour" (Pharaonic S4) | Yes, granaries. **Confirmed**: "Massive royal silos stood in a large compound" (X9) | None. None found | No: royal expeditions. **Confirmed**: Lebanon timber, Punt from Sahure (Pharaonic S3). Private foreign trade `UNVERIFIED` | Pharaonic S1, S3, S4; X8, X9 |
| polis | Coin. **Confirmed**: "Pericles was also the first to institute pay for service in the law-courts." (X13) | Coin, indirect. **Confirmed**: "Most taxes were indirect: market taxes, port taxes, import-export taxes, and taxes on foreigners" (X15) | No. None found | Yes. **Confirmed**: bread and meal sold "at a price proportionate to that of wheat" (X13) | Yes. **Confirmed**: "Trade was carried out by private individuals and not organized by the state." (X15) | X13, X15 |
| mining_free_town | Coin. **Confirmed** as wages: "většinou jako námezdní dělníci" [mostly as wage labourers] (Mining Free Town S5); coin as medium is inference | Royalty share of ore plus coin. **Confirmed** for the royal urbura share (Mining Free Town S5). A tax in coin: not in the sources read, `UNVERIFIED` | No. None found | No. **Partial**: miners pressed the council "to maintain fair prices" (X21, 1530s-40s) | Yes. **Partial**: the code "zakazovala jeho vývoz za hranice státu" [banned silver's export] (X18); who traded abroad `UNVERIFIED` | Mining Free Town S5; X18, X21 |
| merchant_republic | Coin. **Confirmed**: "Every Saturday was payday, and workers received their cash payments at the front gate." (Merchant Republic S4, undated); monthly lire in 1430 (X39) | Coin, indirect. **Confirmed**: "The Venetian state drew its financial resources first of all from indirect taxes" (X38) | Yes, state grain. **Confirmed**: "celle de grenier ducal à l'usage du petit peuple et celle de place de marché" [a ducal granary for the poor, and a marketplace] (X36) | Yes. **Confirmed**: "logique anticyclique destinée à atténuer les fluctuations des prix" [counter-cyclical logic to damp price swings]; "le prix du pain étant fixe" [bread price fixed] (X36) | Yes. **Confirmed**: state convoys leased by auction to merchants (Merchant Republic S5) | Merchant Republic S4, S5; X36, X38, X39 |
| monarchy | Coin plus grain liveries. **Confirmed**: accounts "tracked wages in kind and cash paid to each of the famuli workers" (X44) | Coin plus kind. **Confirmed** in coin: scutage (Monarchy S4), wool custom (X46). Week-work: "less than a third of villein households" (X45). In kind: `UNVERIFIED` | No. A royal storehouse feeding subjects: `UNVERIFIED` | Yes. **Confirmed**: the assizes "regulated the price, weight, and quality of the bread and beer" (X40) | Yes. **Confirmed**: wool exported by English and foreign merchants (X46) | Monarchy S4; X40, X44-X46 |
| jarldom | None. `UNVERIFIED` (no source read mentions wages) | Kind. **Confirmed** for Norway: veitsla, "fritt underhold for kongen og hans følge" [free maintenance for the king and his following] (X54). **Partial** for Iceland: dues "Initially ... paid in silver" (X53) | No. **Debated**: huseby farms as "collection and storage points for the taxes" (X55), 10th or more likely 11th c. | No. **Confirmed** for the period: Icelandic price controls are in sources after 1050 (X53) | Yes. **Confirmed**: trading town of Kaupang, c. 800-930 (X50); raiding-trading crews (Jarldom S8, labeled popular retelling) | Jarldom S8; X50, X53-X55 |
| clan_chiefdom | None. **Labeled simplification**: soldiers "exacted their provisions and wages (often in kind)" (X58) | Kind. **Confirmed**: tenants "provided food rents to support the lord's household" (X59); billeting as "coyne and livery" (X59) | No. None found | No. None found | Yes. **Confirmed**: hides "came to dominate Ireland's exports" (X58) | X58, X59 |
| holy_lordship | None. None found | Kind and labour. **Confirmed**: *patan*, "the most common term for tribute in the form of goods or labor" (X67) | No. None found | No. None found | Yes: a generic game default, no claim. Who traded `UNVERIFIED` | X67 |
| shogunate | Rice stipends. **Confirmed**: "members of the military received their salaries in rice, which they subsequently sold for cash to brokers" (X30) | Kind (rice). **Confirmed**: nengu under kokudaka (Shogunate S2; X29) | Yes, reserve rice. **Confirmed**: kakoimai, first ordered in 1683 (X33) | Yes. **Confirmed**: 1730, "The purpose of this authorization is to raise rice prices" (X30); raw silk "at the price set in Nagasaki" (X32) | No. **Confirmed**: "No Japanese is permitted to go abroad." (X32, 1635) | Shogunate S2; X29, X30, X32, X33 |
| ecclesiastical_principality | Coin plus kind. **Confirmed**: "wöchentlich 5 Würzburger Schillinge, 2 Malter Korn vom Zehnten" [5 Würzburg shillings a week, 2 malter of tithe grain] (X71, 1539) | Kind (tithe) plus coin (tolls). **Confirmed**: tithe in money or produce (Ecclesiastical S3); a gulden per Fuder of wine, from 1468 (X72) | Yes. **Confirmed**: tithe grain "in die Speicher des Stifts" [into the chapter's granaries] (X71); town grain reserves ordered 1531 (X70) | Yes. **Confirmed**: grain no dearer than "für sieben Pfund" [for seven pounds] (X70, 1483); market rules (X73) | Yes. **Confirmed** for town merchants and Rhine tolls (X69, X72) | Ecclesiastical S3; X69-X73 |
| military_order_state | Coin. **Confirmed**: Marienburg sold by mercenaries "in payment of outstanding wages" (X78, 1457); wage rates set for harvest workers (X77, 1408) | Coin plus kind. **Confirmed**: "1 Cologne Denar or 5 Kulmian Denars. as well as 2 marks' weight of bee-wax" (X74) | Yes, castle granaries. **Confirmed**: kept "um für Notzeiten Rückhalte zu schaffen" [to build reserves for hard times] (X79) | Yes. **Confirmed**: "ein fester Verkaufspreis für das Bier" [a fixed selling price for beer] (X77) | Yes. **Confirmed**: "about 90% of the trade turnover of the Teutonic Order derived from the Prussian towns" (X76) | X74, X76-X79 |
| sultanate | Coin. **Confirmed** for soldiers and officials (Sultanate S4, S6); farm labour mostly "unpaid family labourers" (X25) | Kind (rural) plus coin (urban), jizya. **Confirmed** (X25; Sultanate S2, S5). Jizya in coin `UNVERIFIED` | No. State granaries `UNVERIFIED`; merchants owed "deliveries at fixed prices" for the capital (X25) | Yes, narh. **Confirmed**: "maximum price setting becomes a regular duty of the Ottoman muhtesib" (X26) | Yes. **Partial**: "Foreign merchants were especially welcome" (X25); ordinary subjects abroad `UNVERIFIED` | Sultanate S2, S4, S5, S6; X25, X26 |

**Period notes**

- **Pharaonic Throne**: the deben weighed "approximately 90 grams in the Ramesside Period and later", and X6's Deir
  el-Medina evidence is Ramesside: both New Kingdom, both unused. Barter values use grain, bread and linen (X6, X7).
  The market scenes are from Saqqara and Abusir: "Nearby Memphis is thus the most likely location" (X7).
- **Clan Chiefdom**: the law tracts date "from the seventh century onwards"; "In the Crith Gablach the sét equalled
  four-fifths of a milk cow" (X61). That is 7th-8th-century evidence, centuries before the model (1250-1600).
- **Holy Lordship**: firm cacao-money evidence is Postclassic; X68 says such items "may have had similar roles in
  earlier times". Classic cacao money stays argued (X66). "there is no Classic Maya textual reference to cacao offered
  as tribute" (X67).
- **Jarldom**: Icelandic price controls and assembly exchange rates come from Grágás and 13th-century sagas (X53),
  after 1050; cloth money "dominates all assemblages after c. 1100" (X52). A cattle or cloth valuation table drawn
  from them is a labeled departure. X47 is Scandinavia-wide; western Norway lacked "market sites and a silver
  currency" (X50).
- **Ecclesiastical Principality**: Würzburg and Bamberg stand for all prince-bishoprics (a simplification). A
  prince-bishop who is not an archbishop-elector mints silver only.
- **Mining Free Town**: wage and price evidence is from 1494 (X19) and the 16th century (X21); the compulsory groschen
  is 1300 (X19).
- **Sultanate**: X25 covers 1500-1800; its farm-labour line is early modern.
- **Merchant Republic**: the Arsenal payday (Merchant Republic S4) is undated; X39 gives 1430.

**`UNVERIFIED` left** (no mechanic rests on these until checked)

- Sapa Empire: Inca trade with outside polities; Chincha merchants and *mindalaes* (seen only on an unattributed page);
  the editors of X1's volume.
- Pharaonic Throne: an Old Kingdom unit of value; price regulation; private foreign trade; markets outside Memphis.
- Polis: state grain stocks or distributions; how the Athenian mint was run.
- Mining Free Town: council price regulation; storehouses; who traded silver and goods abroad; a tax in coin.
- Merchant Republic: the Arsenal payday date; non-citizens in galley auctions; private shipping rules.
- Monarchy: a royal storehouse that fed subjects; the share of rents in coin and in kind.
- Jarldom: wages; Norwegian price rules; veitsla as a fixed tax before 1050.
- Clan Chiefdom: price regulation; storehouses; a late-medieval cattle unit of account.
- Holy Lordship: wages; storehouses; price regulation; who carried long-distance trade.
- Shogunate: villagers' use of coin before the late 18th century (X28).
- Ecclesiastical Principality: peasants paying tithe in coin in a given see; prince-bishops' foreign-trade rules.
- Military Order State: dues of Prussian-law peasants against Kulm-law settlers.
- Sultanate: state granaries; ordinary subjects trading abroad; jizya paid in coin.

**Corrections to spec 06 section 3**

- **Sultanate**: "Coin market" becomes **mixed** (X25); "jizya in coin" is `UNVERIFIED`.
- **Pharaonic Throne**: "Rations" becomes **rations plus local barter**, barter **confirmed** (X7).
- **Holy Lordship**: "Barter" becomes **marketplace exchange without coin**, plus tribute in kind (X65, X67).
- **Sapa Empire**: the source "Earle, The Inca as a Nonmarket Economy" (academia.edu 885136) is **La Lone, 1982** (X1).
  Earle co-edited an earlier volume that La Lone cites.
- **Monarchy**: labour dues "may have been as little as 8 per cent" of seigniorial production by 1300 (X45).
- **Clan Chiefdom**: "cattle as the unit of value" is early law only (X61); the role of coin is **debated** (X56,
  X58), so coin stays marginal and tied to trade and war.
- The other spec statuses (`UNVERIFIED`) become **Confirmed** for the mode, with the gaps listed above.

**Sources**

- X1 D. E. La Lone, "The Inca as a Nonmarket Economy: Supply on Command versus Supply and Demand", in *Contexts for
  Prehistoric Exchange* (Academic Press, 1982), ch. 13. https://www.academia.edu/885136 (book chapter, academia.edu page)
- X3 R. A. Covey and J. A. Dalton, *Economies of the Inca World* (Cambridge UP, 2025). https://www.cambridge.org/core/elements/abs/economies-of-the-inca-world/5F1007353487E9EAB579AB0E381150BB (abstract only)
- X5 H. Lechtman and F. Y. Wolf, introduction to J. V. Murra, *Reciprocity and Redistribution in Andean
  Civilizations* (HAU Books, 2020). https://haubooks.org/wp-content/uploads/2019/12/Murra-Reciprocity-and-Redistribution-in-Andean-Civilizations.pdf (book, open access)
- X6 B. Haring, "Economy", *UCLA Encyclopedia of Egyptology*, 2009. https://escholarship.org/content/qt2t01s4qj/qt2t01s4qj.pdf (peer-reviewed encyclopedia)
- X7 N. van de Beek, "Saqqara scenes: Women in the marketplace", n.d. https://nickyvandebeek.com/wp/wp-content/uploads/Beek_N_van_de_Saqqara_scenes_Women_in_the_marketplace.pdf (short scholarly article, author's site)
- X8 Ancient Egypt Research Associates (AERA), "Feeding Pyramid Workers", n.d. https://aeraweb.org/feeding-pyramid-workers/ ;
  R. Redding, B. V. Hunt, "Pyramids and Protein". https://aeraweb.org/pyramids-and-protein/ (excavation team pages)
- X9 AERA, "The Lost City of the Pyramid Builders (Heit el-Ghurab)", n.d. https://aeraweb.org/projects/lost-city/ (excavation team page)
- X13 Aristotle, *The Athenian Constitution*, tr., Avalon Project, Yale Law School. https://avalon.law.yale.edu/ancient/athe3.asp ;
  https://avalon.law.yale.edu/ancient/athe6.asp ; https://avalon.law.yale.edu/ancient/athe7.asp (primary source)
- X15 D. T. Engen, "The Economy of Ancient Greece", EH.Net Encyclopedia (Economic History Association), 2004. https://eh.net/encyclopedia/the-economy-of-ancient-greece/ (scholarly encyclopedia)
- X16 H. Preston (ed.), "Tetradrachmon of Athens - 2014.02", ANU Classics Museum. https://slll.cass.anu.edu.au/classics-museum/catalogue/objects/tetradrachmon-athens-201402 (university museum page)
- X17 Münzkabinett, Staatliche Museen zu Berlin, "Böhmen: Wenzel II., Prager Groschen 1300-1305", object 18214104. https://ikmk.smb.museum/object?id=18214104&lang=en (museum catalogue, German)
- X18 P. Hampl, "Pražské groše, aneb jak to vše začalo", Česká numismatická společnost, 2009. https://www.cnspg.cz/article/s12-2-prazske-grose-aneb-jak-to-vse-zacalo?action=showFull (numismatic society article, Czech)
- X19 O. Puche Riart and L. F. Mazadiego Martínez, "Kutná Hora (República Checa): ciudad minera patrimonio mundial",
  *De Re Metallica* 18, 2012. https://dialnet.unirioja.es/descarga/articulo/4076935.pdf (journal article, Spanish)
- X21 V. Pohanka, *The Representation of the Kutná Hora Mining Community (1443-1547)*, dissertation, University of
  Pardubice, 2025. https://hdl.handle.net/10195/86425 (doctoral dissertation)
- X23 Numismatic Museum of Athens, "Akche Muhammad II. NM SB 620", 2024-25. https://www.nummus.gr/en/project/akche-muhammad-ii-nm-sb-620/ (museum page)
- X25 Ş. Pamuk, "The Evolution of Factor Markets in the Ottoman Empire, 1500-1800", GEHN conference paper, LSE, n.d. https://www.lse.ac.uk/Economic-History/Assets/Documents/Research/GEHN/GEHNConferences/conf6/Conf6-SPamuk.pdf (conference paper)
- X26 İ. Selçuk, "Ottoman Market Regulation and Inspection in the Early Modern Period", *Adalya*, 2021. https://doi.org/10.47589/adalya.1036731 (peer-reviewed article)
- X28 Bank of Japan Currency Museum (IMES), "Historical events and currencies in use: Early Modern Times". https://www.imes.boj.or.jp/cm/english/history/content/ (central bank museum page)
- X29 Bank of Japan Currency Museum, permanent exhibition catalogue, p. 39. https://www.imes.boj.or.jp/cm/collection/tenjizuroku/mod/book/pageindices/index39.html (museum catalogue, Japanese)
- X30 M. D. West, "Private Ordering at the World's First Futures Exchange", *Michigan Law Review* 98(8), 2000. https://repository.law.umich.edu/cgi/viewcontent.cgi?article=2780&context=mlr (law review article)
- X32 "The Edict of 1635 Ordering the Closing of Japan", in D. J. Lu (ed.), *Japan: A Documentary History* (1997), Asia
  for Educators, Columbia University. https://afe.easia.columbia.edu/main_pop/ps/ps_japan-tokugawa-edicts-foreigners.htm ;
  http://users.wfu.edu/watts/w03_Japancl.html (primary source in translation)
- X33 S. Iwao et al., "Kakoimai", *Dictionnaire historique du Japon* 11, 1985. https://www.persee.fr/doc/dhjap_0000-0000_1985_dic_11_1_909_t1_0057_0000_5 (scholarly dictionary, French)
- X34 Museo Archeologico Nazionale di Venezia, "La zecca di Venezia: una prestigiosa storia più che millenaria", 2022. https://archeologicovenezia.cultura.gov.it/en/blog/stories-of-piazza-san-marco/la-zecca-di-venezia-una-prestigiosa-storia-piu-che-millenaria/ (state museum page, Italian)
- X36 F. Faugeron, "L'alimentation du petit peuple urbain à Venise à la fin du Moyen Âge", seminar text, École normale
  supérieure, 2011. https://www.histoire.ens.fr/IMG/file/Menant/Faugeron,%20Alimentation%20petit%20peuple%20%C3%A0%20Venise.pdf (unpublished scholarly paper, French)
- X38 L. Pezzolo, "The Venetian economy, 1400-1797", in a Brill companion to Venetian history, 2013. https://www.academia.edu/4536629/The_Venetian_economy_1400_1797 (book chapter, academia.edu)
- X39 G. Caniato, "L'Arsenale: maestranze e organizzazione del lavoro", *Storia di Venezia* (Treccani, 1996). https://www.treccani.it/enciclopedia/l-arsenale-maestranze-e-organizzazione-del-lavoro_%28Storia-di-Venezia%29/ (scholarly history, Italian)
- X40 J. S. Arkenberg (intro), "Medieval Sourcebook: The Assizes of Bread, Beer, & Lucrum Pistoris", Fordham
  University (Statutes of the Realm I, 1810). https://sourcebooks.fordham.edu/source/breadbeer.asp (primary text with scholarly intro)
- X41 M. Allen, "The volume of the English currency, 1158-1470", *Economic History Review* 54(4), 2001. https://www.academia.edu/28616184/The_volume_of_the_English_currency_1158_1470 (journal article, excerpt read)
- X42 G. M. Stack, "English mint administration, moneyers and monetary reform in the reign of Henry II, 1154-1189",
  PhD dissertation, Fordham University (year not shown). https://research.library.fordham.edu/dissertations/AAI3125026/ (abstract only)
- X43 S. Letters, *Gazetteer of Markets and Fairs in England and Wales to 1516* (List and Index Society, 2003; IHR web
  edition). https://archives.history.ac.uk/gazetteer/fullintro.html (university research resource)
- X44 J. Claridge and J. Langdon, "The composition of famuli labour on English demesnes, c.1300", *Agricultural History
  Review* 63(2), 2015. https://www.bahs.org.uk/AGHR/PDFS/ARTICLES/63_2_ClaridgeLangdon.pdf (journal article)
- X45 B. M. S. Campbell, "Factor markets in England before the Black Death", GEHN conference paper, LSE, n.d. https://www.lse.ac.uk/Economic-History/Assets/Documents/Research/GEHN/GEHNConferences/conf6/Conf6-BCampbell.pdf (conference paper)
- X46 The National Archives (UK), "Medieval customs accounts". https://www.nationalarchives.gov.uk/help-with-your-research/research-guides/medieval-customs-accounts (archive research guide)
- X47 Swedish History Museum, The Viking World, "Lost silver speaks of trade". https://vikingar.historiska.se/objects.php?e=&l=en&showcase=f3383a38-e405-4653-9483-6e3d8ebe6f82 (museum page, Scandinavia-wide)
- X48 University of Oslo Coin Cabinet, "Year 995: Norway's first coin". https://dokpro.uio.no/umk_eng/tidsreise/995.html (university museum page)
- X49 B. Malmer, review of K. Skaare, *Coins and Coinage in Viking-Age Norway*, *Scandinavian Economic History Review*
  24(2), 1976. https://www.tandfonline.com/doi/pdf/10.1080/03585522.1976.10407850 (scholarly review)
- X50 D. Skre (ed.), *Things from the Town: Artefacts and Inhabitants in Viking-age Kaupang* (University of Oslo, 2011),
  NVA record. https://nva.sikt.no/registration/0198cc79c4af-78ef9b95-5b6a-452b-a3d1-faa3d0bb1afa (abstract only)
- X52 M. Hayeur Smith, "Thorir's bargain: gender, vaðmál and the law", *World Archaeology* 45(5), 2013. https://par.nsf.gov/servlets/purl/10077867 (journal article, author copy)
- X53 W. Gogłoza, "Anarchist Visions of the Medieval Icelandic Non-State Socio-Political Order", *Krakowskie Studia z
  Historii Państwa i Prawa*, 2018. https://ejournals.eu/en/journal_article_files/full_text/018ecec1-053a-7163-b90b-38b05018674e/download (journal article)
- X54 Store norske leksikon, "veitsle". https://snl.no/veitsle (encyclopedia, Norwegian)
- X55 F. Iversen, chapter on huseby farms and royal dues, in L. E. Christensen, T. Lemm, A. Pedersen (eds), *Husebyer*
  (National Museum of Denmark, 2016). https://www.khm.uio.no/om/organisasjon/arkeologisk-seksjon/ansatte/frodeiv/frodes-artikler/iversen-2016-huseby-and-taxation.pdf (book chapter)
- X56 D. W. Dykes, "The Anglo-Irish coinage of Henry VI", *British Numismatic Journal* 84, 2014. https://www.britnumsoc.org/publications/Digital%20BNJ/pdfs/2014_BNJ_84_8.pdf (journal article)
- X57 National Museum of Ireland, "950-1450: Vikings, Normans and Medieval Mints". https://www.museum.ie/en-IE/collections-research/art-and-industry-collections/art-industry-collections-list/numismatics/airgead-a-thousand-years-of-irish-coins-currency/950-1450-vikings,-normans-and-medieval-mints (museum page)
- X58 T. Farrell, "The Sinews of War: Financing Irish Resistance on the Fringes of the 'First English Empire'",
  *Journal of British Studies* 65, 2026. https://www.cambridge.org/core/services/aop-cambridge-core/content/view/772F215AEF0AF113D367B0CF6A06E137/S0021937126103025a.pdf/the-sinews-of-war-financing-irish-resistance-on-the-fringes-of-the-first-english-empire.pdf (journal article)
- X59 L. McInerney, "The West Clann Chuiléin Lordship in 1586: Evidence from a Forgotten Inquisition", Clare County
  Library. https://clarelibrary.ie/eolas/coclare/history/the_west_clann_chuilein/the_west_clann_political_economy.htm (scholarly article, public-library site)
- X60 J. Cherry, "Colonial appropriation of Gaelic urban space: creating the first Ulster plantation town", DCU DORAS.
  https://doras.dcu.ie/21473/1/14_SCAN.pdf (journal article; journal not stated)
- X61 F. McCormick, "Exchange of livestock in Early Christian Ireland, AD 450-1150", *Anthropozoologica* 16, 1992. https://sciencepress.mnhn.fr/sites/default/files/articles/pdf/az1992n16a3.pdf (journal article)
- X62 G. Márkus, *Adomnán's 'Law of the Innocents'* (Kilmartin House Trust, 2008). https://eprints.gla.ac.uk/253896/1/253896.pdf (translation with notes)
- X63 R. Carrasco Vargas, V. A. Vázquez López, S. Martin, "Daily life of the ancient Maya recorded on murals at
  Calakmul, Mexico", *PNAS* 106(46), 2009. https://pmc.ncbi.nlm.nih.gov/articles/PMC2780771/ (journal article)
- X64 S. Boucher and L. J. Estupiñán Quiñones, "Entre mercados, ferias y festines: los murales de la Estructura Sub I-4
  de Chiik Nahb, Calakmul", 2007. https://dialnet.unirioja.es/descarga/articulo/2916369.pdf (journal article, Spanish)
- X65 S. R. Hutson, R. E. Terry, B. H. Dahlin, "Marketing within Chunchucmil", in E. King (ed.), *The Ancient Maya
  Marketplace* (2015). https://uknowledge.uky.edu/cgi/viewcontent.cgi?article=1015&context=anthro_facpub (book chapter)
- X66 J. P. Baron, "Making money in Mesoamerica", *Economic Anthropology* 5(2), 2018. https://anthrosource.onlinelibrary.wiley.com/doi/10.1002/sea2.12118 (abstract only)
- X67 A. Tokovinine and D. Beliaev, "People of the Road: Traders and Travelers in Ancient Maya Words and Images", in
  K. Hirth, J. Pillsbury (eds), *Merchants, Markets, and Exchange in the Pre-Columbian World* (Dumbarton Oaks, 2013). https://www.researchgate.net/publication/283018237_People_of_the_Road_Traders_and_Travelers_in_Ancient_Maya_Words_and_Images (book chapter)
- X68 A. E. Foias, "Tribute Lists and Bureaucrats? Understanding Classic Maya Politics", in *Regimes of the Ancient
  Maya* (Oxford UP, 2026), ch. 6. https://academic.oup.com/book/63701/chapter/590655120 (book chapter, text as served)
- X69 Münzkabinett der Staatlichen Museen zu Berlin, objects 18206180 (Mainz gulden) and 18206611 (Teutonic Order
  schilling). https://ikmk.smb.museum/object?id=18206180 ; https://ikmk.smb.museum/object?id=18206611 (museum catalogue, German)
- X70 Universität Würzburg, database of Lorenz Fries' *Hohe Registratur*, entries 2237 (1483) and 2248 (1531). https://www.historisches-unterfranken.uni-wuerzburg.de/fries/fries-results.php?eintrag=2237 ;
  https://www.historisches-unterfranken.uni-wuerzburg.de/fries/fries-results.php?eintrag=2248 (university source database)
- X71 Generaldirektion der Staatlichen Archive Bayerns, Findmitteldatenbank, StAWü Stift Neumünster Würzburg Urkunden
  1439 (1 June 1539). https://www.gda.bayern.de/service/findmitteldatenbank/Archivalie/b8150a8b-dc61-4a3a-9de0-13c2891c3153 (archive calendar entry)
- X72 Historisches Lexikon Bayerns, "Weinbau in Franken". https://www.historisches-lexikon-bayerns.de/Lexikon/Weinbau_in_Franken (encyclopedia, German)
- X73 C. Esch, "Topographie und Wirtschaft: ... Bamberg im Spiegel der Markt- und Handelsrechte", in *Handel, Händler
  und Märkte in Bamberg* (Ergon, 2015). https://fis.uni-bamberg.de/server/api/core/bitstreams/a876cd8a-4b04-44e9-a118-2da70698b41e/content (book chapter)
- X74 L. Pósán, "The Kulmian letters patent of the Teutonic Order of 1233", *Acta Classica Univ. Scient. Debrecen.* 46,
  2010. https://dea.lib.unideb.hu/server/api/core/bitstreams/3ab34a2a-3d62-475d-bf85-70d7b75d93d6/content (journal article)
- X76 R. Czaja, "Economic, social and political aspects of the trade of the Teutonic Order in Prussia" (Routledge,
  2018). https://www.taylorfrancis.com/chapters/edit/10.4324/9781315158211-6/economic-social-political-aspects-trade-teutonic-order-prussia-roman-czaja (abstract only)
- X77 K. Neitmann, "Die Landesordnungen des Deutschen Ordens in Preußen im Spannungsfeld zwischen Landesherrschaft und
  Ständen" (Oldenbourg/De Gruyter, 1992). https://doi.org/10.1524/9783486595628-008 (book chapter, text as served)
- X78 OME-Lexikon, University of Oldenburg, "Marienburg/Malbork". https://ome-lexikon.uni-oldenburg.de/en/places/marienburg-malbork (university encyclopedia)
- X79 G. Vercamer, "Die Hausämter auf der Marienburg. Wirtschaftsführung und Wirtschaftsräume (1309-1457)", *Vestigia
  Prussica* (V&R unipress, 2019). https://doi.org/10.14220/9783737008839.265 (book chapter, text as served)

Source notes: X7, X18 and X19 are lighter sources (short article, society article, heritage-society journal); each
claim resting on them is also supported by another source or labeled. X58 (2026) argues against the older view in
X56; no hard rule rests on either.

<a id="basis-religion"></a>
## 20. Religion: traditions, clergy, sacred buildings, customs (Religion module, spec 07)

Spec 07 asks for a Historical Basis entry for every tradition (deliverable 2). Because of its length (nine traditions,
sources F1-F246, opened and read in December 2026), section 20 is kept in its own file:
[`../religion/historical-basis.md`](../religion/historical-basis.md). The religion datapack cites its anchors
(`basis-religion-<tradition> F<n>`), not this stub. Section 20.10 there lists non-Wikipedia sources found for claims
that sections 12 and 13 cite to Wikipedia (Military Order S3, Sultanate S3 and S8; Sultanate S2 stays `UNVERIFIED`)
and sources the inference that conversion ends the jizya payment (F230); sections 12 and 13 are not changed by it.

<a id="basis-capitals"></a>
## 21. Capitals: seats, capital institutions and core-building unlocks (Capitals module, spec 08)

Spec 08 asks for a Historical Basis entry for every core-building unlock and archetype (deliverable 5). Because of its
length (13 governments, sources C1-C247, opened and read in December 2026), section 21 is kept in its own file:
[`../capitals/historical-basis.md`](../capitals/historical-basis.md). It covers each government's seat and any
documented loss of it, the six capital huts, the unlock table as corrected in Phase 0 (D-C13), and the capital-loss
shock bands (21.14). The capitals datapack will cite `basis-capitals C<n>` or `basis-<gov> S<n>`. Working notes there
also flag a correction to this file for a later edit: the article linked as Holy Lordship S3 is C. D. Cheek's (2003),
not Fash et al.'s (`notes/capitals/history-japan-americas.md`, "Corrections to the Historical Basis sources").

<a id="basis-overhaul"></a>
## 22. Settlement and Diplomacy Overhaul: governors, decrees, capture, casus belli, minor factions (spec 10)

Spec 10 asks Rule 1 questions for governors, Provincial Decrees, casus belli, minor factions and what follows a capture,
for all 13 governments. Section 22 is kept in its own file because of its length (sources V1-V89, opened and read on
2026-12-08): [`../overhaul/historical-basis.md`](../overhaul/historical-basis.md). The overhaul datapack will cite
`basis-overhaul V<n>` or the sections here. Its section 22.6 flags a correction to this file for a later edit: Sapa
S2 names the inspector "tokoyrikoq", but V29 gives toqrikoq as the provincial governor, separate from the inspector.
