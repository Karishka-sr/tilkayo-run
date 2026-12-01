# Руководство по релизу

## Как выпустить новую версию

1. Обнови версию в `app/build.gradle`:
   - `versionCode` — увеличить на 1;
   - `versionName` — поднять номер (например `4.1` → `4.2`).
2. Собери подписанный APK:
   ```
   ./gradlew assembleRelease
   ```
3. Проверь, что APK подписан:
   ```
   apksigner verify app/build/outputs/apk/release/app-release.apk
   ```
4. Закоммить и запушь:
   ```
   git add -A && git commit -m "v4.2: ..."
   git push origin master
   ```
5. Создай GitHub Release:
   - тег: `v4.2` (тег по `master`);
   - имя: `Tilkayo Run v4.2 — <что нового>`;
   - приложи APK из `app/build/outputs/apk/release/app-release.apk` (переименуй в `tilkayo-run-v4.2.apk`);
   - в теле — список изменений и заметки для игроков.

## Чек-лист перед выпуском

- [ ] Бильярд: `./gradlew assembleRelease` — BUILD SUCCESSFUL
- [ ] Подпись: `apksigner verify` — OK
- [ ] Новый versionCode выше предыдущего
- [ ] README.md обновлён (новые фичи, скриншоты)
- [ ] ROADMAP.md отмечены выполненные задачи
- [ ] Готовый APK загружен в Assets релиза и качается по прямой ссылке
- [ ] Скачанный с GitHub APK совпадает байт-в-байт с локальным (проверка `cmp`)

## Совпадение байт-в-байт после загрузки

```
curl -L -o dl.apk https://github.com/Karishka-sr/tilkayo-run/releases/download/<тег>/tilkayo-run-v<версия>.apk
cmp dl.apk app/build/outputs/apk/release/app-release.apk && echo OK
```