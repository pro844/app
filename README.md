# Offline Alarm with ESP32 BLE Snore Monitor

Android-додаток для локального будильника та прийому сигналу про хропіння від ESP32. Додаток працює без Telegram і без інтернету: ESP32 передає короткий BLE-сигнал, Android запускає локальний звук, вібрацію та екран сповіщення.

Проєкт побудований на Kotlin, Jetpack Compose, Material 3, DataStore, `AlarmManager` і foreground-сервісах.

## Що потрібно

### Android

- Android 8.0 або новіша версія; рекомендовано Android 12+.
- Телефон і ESP32 повинні знаходитися поруч під час роботи.
- Для Android 12+ потрібні дозволи `BLUETOOTH_SCAN` і `BLUETOOTH_CONNECT`.
- На HyperOS/MIUI/Xiaomi іноді потрібні Autostart, розміщення в списку недавніх і режим батареї `Без обмежень`.

### ESP32

- ESP32-C3/C6/S3 або інша плата з BLE.
- Класичний Bluetooth не потрібен: проєкт використовує BLE GATT.
- Мікрофон MS4030 на I2S для локального визначення рівня або ритму храпу.
- Рекомендований формат — Nordic UART Service.

| Параметр                   | Значення за замовчуванням              |
| -------------------------- | -------------------------------------- |
| GATT Service UUID          | `6E400001-B5A3-F393-E0A9-E50E24DCCA9E` |
| Notify Characteristic UUID | `6E400003-B5A3-F393-E0A9-E50E24DCCA9E` |
| Подія храпу/тривоги        | `SNORE_ON`, `1` або `ON`               |
| Зупинка тривоги            | `SNORE_OFF`, `0` або `OFF`             |

Не потрібно передавати аудіопотік. Шум рахують локально на ESP32 і пересилають лише короткі події.

## Збірка APK

1. Встановіть Android SDK API 35 і JDK 17.
2. Задайте `ANDROID_HOME` або `ANDROID_SDK_ROOT`.
3. Для Ubuntu ARM/aarch64 встановіть JDK:

```sh
sudo apt update
sudo apt install openjdk-17-jdk-headless
```

4. Переконайтеся, що `local.properties` містить шлях до SDK:

```properties
sdk.dir=/home/lex/Android/Sdk
```

5. Запустіть перевірки та збірку:

```sh
cd /home/lex/disk_D/script/app_android
./gradlew testDebugUnitTest assembleDebug
```

Результат:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Встановлення на телефон

Через USB і Android Platform Tools:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Якщо стара версія вже встановлена і підпис не дозволяє оновлення, видаліть стару версію або встановіть відповідний APK.

Через GitHub Actions проєкт збирається workflow `android-debug.yml`. Завантажте artifact `offline-alarm-debug/app-debug.apk` і встановіть його:

```sh
adb install -r offline-alarm-debug/app-debug.apk
```

## Налагодження ESP32 і підключення

### Крок 1: перевірити ESP32 у nRF Connect

1. Встановіть nRF Connect.
2. Увімкніте BLE і сканування.
3. Знайдіть ESP32 за Bluetooth-ім’ям.
4. Підключіть пристрій.
5. Відкрийте Nordic UART Service або власний GATT Service.
6. Підпишіться на Notify Characteristic.
7. Переконайтеся, що ESP32 присилає `1`, `0`, `SNORE_ON` або `SNORE_OFF`.

Коли ESP32 шле `SNORE_ON`, має запуститися будильник. Коли ESP32 шле `SNORE_OFF`, будильник має зупинитися.

### Крок 2: налаштувати Android-додаток

1. Відкрийте **Offline Alarm**.
2. Натисніть **Grant notification permission**.
3. Натисніть **Grant Bluetooth permissions**.
4. Увімкніть Bluetooth і дозвольте Bluetooth-пошук у системних налаштуваннях телефона.
5. У поле `ESP32 Bluetooth name` введіть точну назву пристрою з nRF Connect.
6. За стандартного Nordic UART UUID залиште UUID без змін.
7. Натисніть **Save BLE configuration**.
8. Увімкніть **BLE monitor enabled**.

Назву пристрою можна залишити порожньою. Тоді Android підключиться до першого пристрою з відповідним GATT Service і Characteristic. Для стабільної роботи краще вказати точну назву.

### Крок 3: перевірити BLE-сигнал

1. Заблокуйте телефон.
2. Нехай ESP32 пришле `SNORE_ON` або `1`.
3. Перевірте один короткий імпульс вібрації. Мелодія для BLE-сигналу не відтворюється.
4. Надішліть `SNORE_OFF` або `0`, щоб скинути стан до наступної події.
5. Відкрийте додаток і перевірте розділ `Event log`.

## Використання таймера

1. Введіть інтервал у хвилинах.
2. Натисніть `Save and schedule`.
3. Або увімкніть перемикач `Timer enabled` для негайного запуску таймера.
4. Час наступного сигналу показано в рядку `Next`.
5. Натисніть `Test alarm now`, щоб перевірити будильник негайно.
6. Натисніть `Test alarm in 10 seconds`, щоб перевірити запуск за 10 секунд.

Кнопки тесту перевіряють локальний будильник, вібрацію та foreground-сервіс окремо від ESP32.

## Керування будильником

- `Dismiss` — повністю зупинити звук і вібрацію.
- `Snooze 5 min` — зупинити поточний сигнал і запланувати наступний через 5 хвилин.
- Повноекранне сповіщення на екрані блокування — залежить від дозволів Android і прошивки.

## Дозволи Android

У розділі `Diagnostics` доступні перевірки:

- Notifications: дозволити сповіщення Android 13+.
- Exact alarms: дозволити точні будильники.
- Battery optimization: вибрати `Не оптимізувати` або `Без обмежень`.

Кнопки відкривають системні налаштування:

- `Grant notification permission`.
- `Open exact alarm settings`.
- `Disable battery optimization`.
- `Open full-screen alarm settings` на Android 14+.

Для BLE необхідні:

- Bluetooth Scan.
- Bluetooth Connect.
- Фоновий доступ після блокування екрана.
- Дозвіл на foreground-сервіс.

## Налаштування Xiaomi/HyperOS

1. Відкрийте параметри додатка.
2. Увімкніть Notifications і повноекранні сповіщення.
3. Відкрийте Battery -> No restrictions/Без обмежень.
4. Увімкніть Autostart, якщо доступно.
5. Закріпіть додаток у списку недавніх.
6. Дозвольте його фонову роботу та запуск у фоні.
7. Перевірте, що системний Bluetooth не вимикається режимом економії енергії.

На деяких прошивках треба окремо дозволити повноекранні сповіщення і точні будильники.

## Як працює підключення

1. `BleSnoreService` запускає сканування BLE.
2. Він шукає пристрій за назвою або Service UUID.
3. Підключається до GATT сервера ESP32.
4. Відкриває Notify Characteristic.
5. Включає CCCD descriptor для сповіщень.
6. При першому `SNORE_ON` у події подає один короткий імпульс вібрації без звуку.
7. Повторні `SNORE_ON` ігноруються, доки не надійде `SNORE_OFF`.
8. При розриві з’єднання додає запис у журнал і повторно запускає сканування через 2 секунди.

## Формати повідомлень ESP32

Android приймає символи у UTF-8 і порівнює текст у верхньому регістрі після видалення пробілів.

Підтримані значення:

- `SNORE_ON`
- `SNORE_OFF`
- `ON`
- `OFF`
- `1`
- `0`

Також текст не повинен точно дорівнювати команді: метод перевіряє, чи містить повідомлення `SNORE_ON` або `SNORE_OFF`.

Приклад логіки Arduino/ESP32:

```cpp
uint8_t value[] = "SNORE_ON";
notifyCharacteristic.setValue(value, sizeof(value) - 1);
notifyCharacteristic.notify();

uint8_t offValue[] = "SNORE_OFF";
notifyCharacteristic.setValue(offValue, sizeof(offValue) - 1);
notifyCharacteristic.notify();
```

Назва змінної залежить від використовуваної BLE-бібліотеки. Головне: ESP32 має оновлювати конкретну Notify Characteristic, а Android має бути підписаний на неї.

## Рекомендована логіка ESP32

1. Зчитувати I2S-аудіо з MS4030.
2. Рахувати RMS або інший рівень шуму локально.
3. Застосувати гистерезу замість миттєвого порогу.
4. Надсилати `SNORE_ON` один раз при підтвердженні події.
5. Не надсилати повторні події частіше одного разу на секунду.
6. Надсилати `SNORE_OFF` після паузи без храпу.
7. Залишати BLE-з’єднання постійним або повторно оголошувати пристрій після роз’єднання.

Приклад стану детектора:

```text
тиша -> нічого не надсилати
високий рівень > 1-3 секунди -> SNORE_ON
низький рівень > 5-10 секунд -> SNORE_OFF
```

Пороги й затримки потрібно підлаштувати під спальню, мікрофон та користувача.

## Журнал подій

Розділ `Event log` показує останні події:

- BLE scan started.
- BLE found ESP32.
- BLE connected.
- BLE notifications enabled.
- BLE payload: SNORE_ON.
- Alarm fired.
- Alarm error.
- BLE disconnected.
- Invalid BLE UUID.

Якщо показано лише `BLE scan started`, перевірте:

1. Bluetooth увімкнений.
2. На Android 12+ видано `BLUETOOTH_SCAN` і `BLUETOOTH_CONNECT`.
3. Назва ESP32 точно збігається.
4. ESP32 має advertising.
5. Додаток не обмежений режимом економії енергії.

Якщо пристрій знайдено, але characteristic не підключено:

1. Перевірте UUID ESP32 і Android.
2. Переконайтеся, що характеристика має Notify property.
3. Перевірте CCCD descriptor.
4. Порівняйте назву і адресу пристрою в nRF Connect.

## ADB перевірка

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant com.lex.offlinealarm android.permission.POST_NOTIFICATIONS
adb shell pm grant com.lex.offlinealarm android.permission.BLUETOOTH_SCAN
adb shell pm grant com.lex.offlinealarm android.permission.BLUETOOTH_CONNECT
adb shell dumpsys alarm | grep -A5 -B2 com.lex.offlinealarm
adb shell cmd appops set com.lex.offlinealarm SCHEDULE_EXACT_ALARM allow
adb shell dumpsys deviceidle whitelist +com.lex.offlinealarm
adb shell cmd appops set com.lex.offlinealarm WAKE_LOCK allow
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p com.lex.offlinealarm
adb shell dumpsys battery unplug
```

Дозволи Bluetooth краще видавати інтерактивно через UI, тому ADB-команди варто використовувати переважно для автоматизації тестового пристрою.

## Перевірка фонової роботи

- Увімкніть BLE monitor.
- Заблокуйте телефон на 5–10 хвилин.
- Надішліть тестову подію ESP32.
- Перевірте появу будильника на заблокованому екрані.
- Перевірте журнал після розблокування.
- Вимкніть екран і перевірте, чи триває BLE-з’єднання.
- Перевірте BLE після перезавантаження телефона.

## GitHub Actions

Push у репозиторій запускає workflow `Build Android debug APK`, або його можна запустити вручну через GitHub Actions.

Artifact містить:

```text
offline-alarm-debug/app-debug.apk
```

## Ручний checklist

- Grant notification permission.
- Grant Bluetooth permissions.
- Disable battery optimization.
- Allow exact alarms.
- Allow full-screen intent на Android 14+.
- Перевірити BLE-сигнал у nRF Connect.
- Ввести точну назву ESP32.
- Перевірити Nordic UART UUID або замінити на UUID GATT пристрою.
- Увімкнути BLE monitor.
- Надіслати `SNORE_ON` і перевірити один короткий імпульс без мелодії.
- Надіслати `SNORE_OFF`, щоб підготувати наступну подію.
- Заблокувати екран і повторити перевірку.
- Дати дозвіл автозапуску та додати додаток у безпечний список батареї.

## Обмеження прошивки

Деякі прошивки Xiaomi/HyperOS ріжуть foreground-сервіси або BLE-підключення:

- Фоновий BLE-сервіс зупиняється після блокування.
- Завдання запускається лише тоді, коли відкрито додаток.
- З’єднання не відновлюється після режиму економії енергії.
- Точні будильники або повноекранні повідомлення потребують ручного дозволу.

Увімкніть Autostart, режим батареї без обмежень, закріплення в недавніх і дозвольте точні будильники та повноекранні сповіщення вручну.

## Безпека і надійність

- Значення BLE не повинні запускати будильник при кожній похибці датчика.
- На ESP32 краще застосувати гистерезу та мінімальну тривалість події.
- Android запускає будильник один раз, доки не отримано `SNORE_OFF`.
- Повторне `SNORE_ON` не створює дубль активного будильника.
- При розриві BLE-з’єднання Android намагається перепідключитися.
- Інтернет не потрібен для роботи будильника.
- Для простої детекції не надсилайте аудіопотік або великі буфери через BLE.

## Поточні обмеження

- Додаток виявляє хропіння на ESP32, а не локально на телефоні.
- ESP32 має самостійно надсилати події з надійним таймингом.
- Клієнт підтримує Nordic UART або ручні Service/Notify UUID.
- Підтримка кількох ESP32-пристроїв одночасно не реалізована.
- Підключення ще потребує перевірки на реальному телефоні.
- Повна збірка ще не перевірена в поточному середовищі через відсутність JDK; встановлення JDK 17 описано вище.
