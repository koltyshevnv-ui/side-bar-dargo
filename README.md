# Слайдбар (Sidebar) 1.9

Приложение для ГУ **Haval Dargo** (GWM V3, Android 9 / API 28). Скрывает штатную левую навигационную панель, которая перекрывает приложения, и добавляет собственную оверлей-панель с кнопками, выдвигаемую свайпом от левого края экрана.

**Версия 1.9** включает: установку и удаление оверлея из приложения, выбор навигационного приложения для кнопки «Навигация», автозапуск панели после загрузки ГУ.

## Требования

- ГУ Haval Dargo (GWM V3), Android 9 / API 28.
- Для сборки: Android SDK build-tools (aapt, zipalign, apksigner), JDK 8+, android.jar уровня API 28.
- Платформенный ключ подписи из вашей прошивки (`plat.pk8` / `plat.pem`) — извлекается владельцем устройства самостоятельно.

## Возможности

- Скрытие/показ штатной левой навигационной панели (RRO-оверлей `ru.dargo.sidebar.overlay`).
- Собственная оверлей-панель 100 dp слева: кнопки «Приложения», «Автомобиль», «Музыка», «Навигация», «Домой», «Назад».
- Выдвижение и скрытие панели свайпом от левого края экрана.
- Установка оверлея прямо из приложения (с прогрессом и обработкой ошибок).
- Выбор навигационного приложения для кнопки «Навигация».
- Автозапуск сервиса панели после загрузки ГУ (`BOOT_COMPLETED`).

## Структура репозитория

- `sidebar-toggle/` — исходники приложения (Java, ресурсы, манифест).
- `overlay-src/` — исходники оверлея `ru.dargo.sidebar.overlay` для самостоятельной сборки.

## Сборка

### 1. Оверлей `ru.dargo.sidebar.overlay`

Оверлей — это RRO-пакет, переопределяющий ресурс `home_menu_layout_width` в `com.android.systemui` на `0dp` (штатная панель сворачивается в невидимую полосу нулевой ширины).

Соберите его из `overlay-src/` своим платформенным ключом вашего устройства:

```bash
aapt package -f -M AndroidManifest.xml -S res -I android.jar -F overlay-unsigned.apk
zipalign -f 4 overlay-unsigned.apk overlay-aligned.apk
apksigner sign --key plat.pk8 --cert plat.pem --out overlay-signed.apk overlay-aligned.apk
```

> **Важно:** платформенный ключ (`plat.pk8`/`plat.pem`) берётся из вашей прошивки. Не публикуйте его.

### 2. Приложение «Сайдбар»

1. Соберите оверлей (шаг 1) и положите его в `sidebar-toggle/assets/overlay.apk`.
2. Соберите приложение: aapt → javac → d8 → zipalign → apksigner (подпись вашим ключом).

```bash
# Пример сборки (пути подставьте свои)
aapt package -f -M AndroidManifest.xml -S res -A assets -I android.jar -J gen -F app-unsigned.apk
javac -source 8 -target 8 -encoding UTF-8 -bootclasspath android.jar -d build/classes src/ru/dargo/sidebar/toggle/*.java gen/ru/dargo/sidebar/toggle/R.java
java -cp d8.jar com.android.tools.r8.D8 --lib android.jar --min-api 28 --output build/dex @classes.txt
# добавьте classes.dex в APK, zipalign, подпишите своим ключом
```

### 3. Установка

1. Установите приложение на ГУ (требуется подпись вашим платформенным ключом, т.к. используется `sharedUserId="android.uid.system"`).
2. В приложении нажмите «Установить оверлей».
3. Перезагрузите ГУ — штатная левая панель скроется.
4. Кнопка «Показать/Скрыть оверлей панель» включает/выключает собственную панель.

## Disclaimer

Данное приложение и оверлей-пакет предназначены для использования на вашем собственном устройстве Haval Dargo. Автор не несёт ответственности за возможный вред устройству, потерю данных или нарушение гарантийных обязательств.

**Важно по авторским правам**

Оверлей-пакет `ru.dargo.sidebar.overlay` является производной работой от системных компонентов прошивки GWM/Haval. Исходники оверлея предоставляются исключительно для самостоятельной сборки владельцем устройства из легально полученной прошивки.

**Запрещено публиковать:**
- Платформенный ключ подписи (`plat.pk8`/`plat.pem`) — секретный ключ прошивки.
- Готовые бинарные файлы оверлея, извлечённые из прошивки.
- Любые файлы из папки прошивки.

## Лицензия

Исходный код приложения: Apache License Version 2.0 — см. [LICENSE](LICENSE).

HEAD
Системные компоненты прошивки: распространяются согласно лицензии производителя прошивки.

Иконки кнопок панели: Material Design Icons (© Google), распространяются по Apache License 2.0. Векторные drawable в `sidebar-toggle/res/drawable/md_*.xml`.

Системные компоненты прошивки: распространяются согласно лицензии производителя прошивки.

# LICENSE

Проект распространяется по лицензии **Apache License 2.0** — полный текст см. в файле [`LICENSE`](LICENSE).

 **Дисклеймер.** Данный оверлей не является официальным продуктом GWM или Android (Google). Проект создан независимым автором и никак не связан с Great Wall Motor и с проектом Android Open Source Project. AOSP и компоненты платформы распространяются по лицензии Apache 2.0 (© The Android Open Source Project). Названия GWM и Android принадлежат их правообладателям и используются исключительно для указания совместимости. Программное обеспечение предоставляется «как есть», без каких-либо гарантий; автор не несёт ответственности за любой ущерб, связанный с использованием оверлея.

**Disclaimer (English).** This overlay is not an official product of GWM or Android (Google). The project is created by an independent author and is in no way affiliated with Great Wall Motor or the Android Open Source Project. AOSP and platform components are distributed under the Apache License 2.0 (© The Android Open Source Project). The names GWM and Android are trademarks of their respective owners and are used solely to indicate compatibility. This software is provided "as is", without warranty of any kind; the author shall not be liable for any damages arising from the use of this overlay.
 f09764d (Замена иконок панели на Material Design Icons (Apache 2.0))
