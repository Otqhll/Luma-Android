# Как устроен мод

Код функций находится в `TMessagesProj/src/main/java/org/telegram/mod/`. При обновлении Telegram удобно сначала перенести эту папку и ресурсы, затем проверить места подключения по таблице.

| Папка | Что в ней | Где подключена |
| --- | --- | --- |
| [homescreen](TMessagesProj/src/main/java/org/telegram/mod/homescreen) | Экран настроек, предпросмотр, обои и параметры строк | `SettingsActivity` открывает раздел, `ProfileActivity.SearchAdapter` добавляет его в поиск |
| [profile](TMessagesProj/src/main/java/org/telegram/mod/profile) | Копирование числового ID пользователя, группы или канала по нажатию | `ProfileActivity` создаёт пункт меню и обрабатывает нажатие |

## Список чатов

- `DialogsActivity.isHomeScreen()` ограничивает оформление главным списком с вкладками папок. `HomeScreenWallpaper.attachTo` добавляет фон под списком.
- `DialogsAdapter` передаёт каждую строку в `HomeScreenSettings.bindRow`. В `DialogCell` остаются параметры отрисовки заголовка, разделителей и миниатюр. При отключении миниатюр сохраняются подписи альбомов и видео.
- Событие `NotificationCenter.homeScreenSettingsChanged` обновляет открытые экраны. Первый аргумент равен `true`, если требуется заново привязать строки списка.
- Параметры всех аккаунтов на устройстве хранятся в `mod_home_screen`. Файл `home_wallpaper.jpg` хранится в `getNoBackupFilesDir()`. При переходе с фото на другой фон приложение удаляет свою копию.

## Ресурсы и обновления

В `TMessagesProj/src/main/res/` лежат `drawable/mod_settings_home.xml` и переводы `values/mod_*.xml`, `values-ru/mod_*.xml`. В [TelegramBuildAppPlugin.kt](buildSrc/src/main/kotlin/org/telegram/plugin/TelegramBuildAppPlugin.kt) обе маски `mod_*.xml` включены в генерацию языковых файлов. При слиянии проверьте, что эти маски сохранились.

В окружении сборки из [README](README.md) выполните

```sh
./gradlew :TMessagesProj_App:generateAfatDebugTelegramStrings :TMessagesProj:testDebugUnitTest
```

На устройстве проверьте следующие сценарии.

1. Найдите «Главный экран» через настройки и поиск. Выберите градиент, измените непрозрачность, затем выберите фото. При отмене выбора прежний фон должен сохраниться.
2. Перезапустите приложение, смените вкладку и тему. Проверьте разделители, миниатюры, выделение непрочитанных и возврат к «Без обоев». Убедитесь, что оформление переписки, архива и выбора получателей осталось прежним.
3. В меню профиля выберите «Скопировать ID». В буфер обмена попадает числовой ID Telegram API без префикса Bot API. В профиле отдельной темы форума пункта нет.
