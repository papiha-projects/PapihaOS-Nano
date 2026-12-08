# PapihaOS Nano

**PapihaOS Nano** — ультралёгкая монолитная оболочка «всё в одном» с режимом **«2 системы в 1»** в строгом чёрно-белом Material-стиле (в эстетике логотипа **PapihaOS**), созданная специально для компактных кнопочных и бюджетных Android-устройств с малым объёмом оперативной памяти.

---

## Концепция и особенности

* **Строгий чёрно-белый Material-дизайн:** контрастный монохромный интерфейс с крупной читаемой типографикой, чёткими карточками и минималистичными векторными иконками.
* **Монолитный движок «всё в одном»:** звонилка, контакты, SMS, аудиоплеер, файловый менеджер, профили звука и базовые настройки работают внутри единой быстрой оболочки без тяжёлых системных переходов Android и лишних фоновых служб.
* **Гибридное управление (Кнопки + Сенсор):** полная адаптация как под 5-позиционный D-Pad, цифровую клавиатуру `0–9` и софт-клавиши (**Ctyon CT07**), так и под сенсорные бюджетные смартфоны линейки.
* **Встроенный `OddMarket` на всех устройствах:** магазин классических игр и лёгких приложений доступен прямо из меню оболочки **PapihaOS Nano** на любом поддерживаемом аппарате.
* **Встроенный Java (J2ME) эмулятор для Ctyon CT07:** эксклюзивный модуль для кнопочной версии с нативным управлением с физической клавиатуры под классические `.jar` игры.
* **Режим «2 системы в 1» (`Boot Android`):** при необходимости перейти в классическую среду Android в меню предусмотрен пункт **`Boot Android`**, открывающий облегчённый **AOSP Launcher3** (No GMS, без заводского мусора и с максимальным запасом свободной ОЗУ).

---

## Целевой арсенал устройств (Nano Device List)

| Device | Status | Download Link | Version | Firmware basis / Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Ctyon CT07** | 🟡 `PLANNED` | — | — | `CT07-V0.6` • Главный флагман ветки (`240×320`, 512 МБ ОЗУ) со встроенным J2ME. Тесты с 1 января. |
| **Digma FIRST XS350 2G** | 🟡 `PLANNED` | — | — | `ft3001pm_20161013` • Сенсорный полигон Nano (`320×480`, 256 МБ ОЗУ). |
| **Alcatel One Touch S'POP 4030D** | 🟡 `PLANNED` | — | — | `4030D_140814` |
| **Fly IQ239** | 🟠 `PAUSED` | — | — | Firmware paused for this reason: The touchscreen and battery on my phone died. Firmware development will continue after the touchscreen and battery is replaced. |
| **Fly IQ449** | 🟡 `PLANNED` | — | — | `SW21` |
| **Fly IQ431** | 🔴 `IN PROGRESS` | — | — | Active development and testing in progress. |
| **Fly IQ430** | 🟠 `PAUSED` | — | — | Firmware paused for this reason: the battery on my phone has swollen. Firmware development will continue after the battery is replaced. |
| **Micromax D303** | 🟡 `PLANNED` | — | — | `SW_V11_HW_V1.0_22052015` |
| **Micromax D200** | 🟠 `PAUSED` | — | — | Firmware paused for this reason: The charging port on my phone died. Firmware development has been temporarily paused and will resume after the port is replaced. |

---

## Дорожная карта (Roadmap)

- [x] Утверждение финальной концепции и монохромного Material-стиля UI
- [ ] Проектирование адаптивных экранов и иконпака (`240×320` / `320×480` / `480×800`)
- [ ] Сборка базового монолитного ядра оболочки (звонки, SMS, контакты, файлы, плеер)
- [ ] Встраивание **`OddMarket`** для всех устройств линейки и J2ME-движка для **Ctyon CT07**
- [ ] Реализация переключателя **`Boot Android`** (AOSP Launcher3)
- [ ] Закрытое тестирование на реальном железе и публикация первых сборок `v1.0`

---

## Связанные проекты

* **[PapihaOS](https://github.com/papiha-projects/PapihaOS)** — основная линейка облегчённых и кастомных прошивок для смартфонов и планшетов.
