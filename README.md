# Побег от Тилкайо (Tilkayo Run)

2D-игра для Android на **Kotlin** (нативный `View` + `Canvas`, без движков и сторонних библиотек).

Ты — маленький бегун. На тебя прыгают и охотятся **тилкайо** (та самая вирусная кошка-тигр
`Leopardus tilcayo`). Кликай/тапай по полю — бегун прыгает в выбранное место. Пока ты в воздухе,
котики тебя не ловят. Продержись как можно дольше — время и есть твой счёт.

## Возможности

- **Главное меню** с кнопками: «Играть», «Как играть», «Выход», переключатель звука и рекорд.
- **Геймплей**: тап по экрану — прыжок в точку; тилкайо спавнятся по краям и прыгают к тебе.
- Плавная сложность: со временем котики появляются чаще.
- Рекорд сохраняется (SharedPreferences).
- Пауза, экран проигрыша, частицы, тряска экрана, squash-and-stretch анимации.
- **Звук**: фоновая чиптюн-мелодия, звуки прыжка/приземления, мяу кота, звук старта и проигрыша.
  Есть кнопка отключения звука.
- Спрайты тилкайо вырезаны из настоящих фотографий.

## Управление

| Действие | Что делает |
|---|---|
| Тап по полю | Прыжок в точку тапа |
| Кнопка «Пауза» | Пауза / продолжить |
| Кнопка динамика | Вкл/выкл звук |
| Кнопка «Назад» | Пауза → меню → выход |

## Сборка

Требуется JDK 17+ и Android SDK (compileSdk 34, build-tools 34.0.0).

```bash
# укажите путь к SDK
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

Для подписи release-сборки создайте `keystore.properties` в корне проекта:

```properties
storeFile=release.keystore
storePassword=***
keyAlias=***
keyPassword=***
```

Без этого файла release-сборка соберётся неподписанной.

## Структура

```
app/src/main/java/com/karishka/tilkayo/
  MainActivity.kt   — Activity, полноэкранный режим, жизненный цикл звука
  GameView.kt       — вся игра: меню, физика, отрисовка, ввод, звук
app/src/main/assets/  — спрайты тилкайо (PNG с прозрачностью)
app/src/main/res/raw/ — музыка и звуковые эффекты (WAV)
art/                  — исходные фото и иконка
```

## Ассеты и лицензии

- **Фотографии тилкайо** — Paola Nogales Ascarrunz, лицензия
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), источник:
  [Wikimedia Commons](https://commons.wikimedia.org/wiki/Category:Leopardus_tilcayo)
  (`Leopardus tilcayo (5x3 cropped).jpg`, `Leopardus tilcayo.jpg`). Спрайты — производные (фон удалён).
- **Мяу кота (CC0)** — «Meow of a Siamese cat — freemaster2.wav»,
  [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Meow_of_a_Siamese_cat_-_freemaster2.wav), CC0.
- **Фоновая музыка и SFX** — синтезированы специально для этого проекта (оригинальные, без внешних сэмплов).
- **Короткие «мяу» в стиле Minecraft-кота** (`cat1.wav`, `cat2.wav`) — оригинальный синтез.
  Официальные звуки кота из Minecraft принадлежат Mojang и в проект **не включены** по лицензионным причинам.

## Лицензия кода

MIT.
