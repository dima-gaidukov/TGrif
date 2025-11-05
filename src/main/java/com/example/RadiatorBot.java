package com.example;

import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class RadiatorBot extends TelegramLongPollingBot {

    // Храним состояние выбора для каждого пользователя
    private final Map<Long, UserFilterState> userStates = new ConcurrentHashMap<>();
    // Список наших радиаторов. В реальном приложении это будет идти из БД.
    private final List<Radiator> allRadiators = new ArrayList<>();


    public RadiatorBot() {
        // Инициализируем список радиаторов (заполняем данными)
        initializeRadiators();
    }

    // Главный метод для запуска бота
    public static void main(String[] args) {
        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(new RadiatorBot());
            System.out.println("Бот успешно запущен!");
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    @Override
    public String getBotUsername() {
        return "@RadiatorRifarbot"; // <-- Вставьте имя вашего бота
    }

    @Override
    public String getBotToken() {
        return "8214013950:AAERdloPTape2d3db-ud_tF0v5dHA3qlRmY"; // <-- Вставьте токен вашего бота
    }

    private Radiator findRadiatorById(String id) {
        for (Radiator radiator : allRadiators) {
            if (radiator.getId().equals(id)) {
                return radiator;
            }
        }
        return null;
    }

    private UserFilterState getUserState(long chatId) {
        return userStates.computeIfAbsent(chatId, k -> new UserFilterState());
    }


    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasCallbackQuery()) {
            CallbackQuery callbackQuery = update.getCallbackQuery(); // ← ДОБАВЬТЕ ЭТУ СТРОКУ
            String callbackData = callbackQuery.getData();
            long chatId = callbackQuery.getMessage().getChatId();
            int messageId = callbackQuery.getMessage().getMessageId();
            try {
                execute(new AnswerCallbackQuery(callbackQuery.getId()));
            } catch (TelegramApiException e) {
                e.printStackTrace();
            }


            //Обработка калькулятора
            if (callbackData.equals("calculator:start")) {
                startCalculator(chatId, messageId);
                return;
            }

            if (callbackData.startsWith("calc_select:")) {
                String[] parts = callbackData.split(":");
                String radiatorId = parts[1];
                int sectionsNeeded = Integer.parseInt(parts[2]); // ← получаем расчётные секции

                Radiator radiator = findRadiatorById(radiatorId);
                if (radiator != null) {
                    // Передаём sectionsNeeded в askForQuantity
                    askForQuantity(chatId, messageId, radiator, sectionsNeeded, "calc");
                }
                return;
            }


            // Обработка выбора количества

            if (callbackData.startsWith("select_radiator:")) {
                String[] parts = callbackData.split(":");
                String radiatorId = parts[1];
                int quantity = Integer.parseInt(parts[2]);
                int sections = Integer.parseInt(parts[3]); // ← получаем количество секций

                Radiator radiator = findRadiatorById(radiatorId);
                UserFilterState state = getUserState(chatId);

                if (radiator != null) {
                    // СОЗДАЁМ КОПИЮ с нужным количеством секций
                    Radiator customRadiator = radiator.withSections(sections);

                    // Теперь создаём selection с кастомным радиатором
                    RadiatorSelection selection = new RadiatorSelection(customRadiator, quantity);
                    state.addRadiatorSelection(selection);
                    showFinalSelection(chatId, messageId, state);
                }
                return;
            }

            // Обработка выбора конкретного цвета
            if (callbackData.startsWith("color:")) {
                String color = callbackData.split(":")[1];
                UserFilterState state = getUserState(chatId);
                state.setFilter("color", color);

                // Показываем результаты с учетом цвета
                showResults(chatId, messageId);
                return;
            }

            if (callbackData.equals("add_comment")) {
                // Сохраняем ID сообщения для возврата
                UserFilterState state = getUserState(chatId);
                state.setLastMessageId(messageId);

                // Запрашиваем комментарий
                SendMessage request = new SendMessage();
                request.setChatId(chatId);
                request.setText("💬 Напишите дополнительную информацию или комментарий к заказу:");

                try {
                    execute(request);
                } catch (TelegramApiException e) {
                    e.printStackTrace();
                }
                return;
            }


            // Обработка действий в финальном выборе
            if (callbackData.equals("add_another")) {
                UserFilterState state = getUserState(chatId);
                // НЕ очищаем выбранные радиаторы - только фильтры для нового выбора
                state.clearFilters(); // очищаем только фильтры, а выбранные радиаторы остаются
                sendFilterQuestion(chatId, "model", "Выберите модель для добавления:");
                return;
            }

            if (callbackData.equals("place_order")) {
                UserFilterState state = getUserState(chatId);
                // Логика оформления заказа
                processOrder(chatId, state);
                return;
            }

            if (callbackData.equals("restart")) {
                UserFilterState state = getUserState(chatId);
                state.clearAll(); // Полный сброс ТОЛЬКО по команде restart
                sendFilterQuestion(chatId, "model", "Начнем заново! Выберите модель:");
                return;
            }

            // Обработка фильтров
            String[] callbackDataParts = callbackData.split(":");
            String filterType = callbackDataParts[0];
            String filterValue = callbackDataParts[1];

            UserFilterState state = userStates.get(chatId);
            if (state == null) {
                state = new UserFilterState();
                userStates.put(chatId, state);
            }

            if ("show_results".equals(filterType)) {
                showResults(chatId, messageId);
                return;
            }

            state.setFilter(filterType, filterValue);

            String nextFilter = getNextFilter(filterType);
            if (nextFilter != null) {
                editFilterQuestion(chatId, messageId, nextFilter, "Отлично! Теперь выберите " + getFilterName(nextFilter) + ":");
            } else {
                showResults(chatId, messageId);
            }
        } else if (update.hasMessage() && update.getMessage().hasText()) {
            long chatId = update.getMessage().getChatId();
            String messageText = update.getMessage().getText();

            UserFilterState state = getUserState(chatId);

            if ("/start".equals(messageText)) {
                userStates.put(chatId, new UserFilterState());
                sendFilterQuestion(chatId, "model", "Выберите модель:");
            }
            // ← ВСТАВЬТЕ ВАШ КОД КАЛЬКУЛЯТОРА ЗДЕСЬ
            else if (state != null && state.getCalculatorStep() != null) {
                try {
                    double value = Double.parseDouble(messageText);

                    if ("area".equals(state.getCalculatorStep())) {
                        state.setCalculatorArea(value);
                        askForHeight(chatId);
                    } else if ("height".equals(state.getCalculatorStep())) {
                        state.setCalculatorHeight(value);
                        calculateAndShowResults(chatId, state.getCalculatorArea(), value);
                        state.setCalculatorStep(null); // сбрасываем шаг
                    }
                } catch (NumberFormatException e) {
                    SendMessage error = new SendMessage();
                    error.setChatId(chatId);
                    error.setText("❌ Пожалуйста, введите число (например: 25 или 2.7)");
                    try {
                        execute(error);
                    } catch (TelegramApiException ex) {
                        ex.printStackTrace();
                    }
                }
            }
            // ← ДАЛЕЕ ИДЁТ СУЩЕСТВУЮЩИЙ КОД
            else if (state != null && state.getLastMessageId() > 0) {
                // Это комментарий к заказу
                state.setComment(messageText);
                // ...
                // Возвращаем к финальному выбору
                showFinalSelection(chatId, state.getLastMessageId(), state);

                // Сбрасываем ID сообщения
                state.setLastMessageId(0);
            }
        }

    }

    private void startCalculator(long chatId, long messageId) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);
        message.setText("🧮 *Калькулятор мощности радиаторов*\n\n" +
                "Введите площадь помещения в м²:");

        // Сохраняем состояние калькулятора
        UserFilterState state = getUserState(chatId);
        state.setCalculatorStep("area");

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private void askForHeight(long chatId) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText("📏 Введите высоту потолков в метрах (например: 2.7):");

        UserFilterState state = getUserState(chatId);
        state.setCalculatorStep("height");

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private void calculateAndShowResults(long chatId, double area, double height) {
        // Расчет мощности
        double basePower = area * 100; // 100 Вт/м²
        double volume = area * height;

        // Поправочный коэффициент на высоту потолков
        double heightCoefficient = 1.0;
        if (height > 2.7 && height <= 3.0) {
            heightCoefficient = 1.2; // +15%
        } else if (height > 3.0 && height <= 3.5) {
            heightCoefficient = 1.25; // +20%
        } else if (height > 3.5) {
            heightCoefficient = 1.3; // +30%
        }

        double requiredPower = basePower * heightCoefficient;

        // Подбор радиаторов
        List<Radiator> suitableRadiators = findRadiatorsByPower(requiredPower);

        SendMessage message = new SendMessage();
        message.setChatId(chatId);

        if (suitableRadiators.isEmpty()) {
            message.setText("❌ Не найдено подходящих радиаторов для требуемой мощности: " +
                    Math.round(requiredPower) + " Вт");
        } else {
            StringBuilder text = new StringBuilder();
            text.append("✅ *Результаты расчета:*\n\n");
            text.append("• Площадь: ").append(area).append(" м²\n");
            text.append("• Высота потолков: ").append(height).append(" м\n");
            text.append("• Требуемая мощность: *").append(Math.round(requiredPower)).append(" Вт*\n\n");
            text.append("💡 *Подходящие радиаторы:*\n\n");

            for (Radiator radiator : suitableRadiators) {
                int sectionsNeeded = (int) Math.ceil(requiredPower / radiator.getHeatOutput());


                text.append("• ").append(radiator.getModel())
                        .append(" ").append(radiator.getCenterDistance()).append("мм")  // добавил высоту
                        .append(" (").append(radiator.getHeatOutput()).append(" Вт/секция)")
                        .append(" - нужно ").append(sectionsNeeded).append(" секций\n");
            }

            text.append("\nВыберите подходящий вариант:");

            message.setText(text.toString());
            message.setParseMode("Markdown");

            // Кнопки для выбора радиатора
            InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
            List<List<InlineKeyboardButton>> rows = new ArrayList<>();


            // В цикле создания кнопок:
            for (int i = 0; i < suitableRadiators.size(); i++) {
                Radiator radiator = suitableRadiators.get(i);
                int sectionsNeeded = (int) Math.ceil(requiredPower / radiator.getHeatOutput());

                List<InlineKeyboardButton> row = new ArrayList<>();
                InlineKeyboardButton button = new InlineKeyboardButton();
                button.setText(radiator.getModel() + " " + radiator.getCenterDistance() + " (" + sectionsNeeded + " секций)");
                // Передаем ID радиатора И расчётное количество секций
                button.setCallbackData("calc_select:" + radiator.getId() + ":" + sectionsNeeded);
                row.add(button);
                rows.add(row);
            }

            // Кнопка возврата
            List<InlineKeyboardButton> backRow = new ArrayList<>();
            InlineKeyboardButton backButton = new InlineKeyboardButton();
            backButton.setText("⬅️ Назад к выбору");
            backButton.setCallbackData("restart");
            backRow.add(backButton);
            rows.add(backRow);

            markup.setKeyboard(rows);
            message.setReplyMarkup(markup);
        }

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private List<Radiator> findRadiatorsByPower(double requiredPower) {
        return allRadiators.stream()
                .filter(r -> r.getHeatOutput() > 0)
                .filter(r -> {
                    String model = r.getModel();
                    int height = r.getCenterDistance();
                    // Фильтруем только нужные комбинации
                    return (model.contains("Base") && (height == 200 || height == 350 || height == 500)) ||
                            (model.contains("Monolit") && (height == 300 || height == 350 || height == 500)) ||
                            (model.contains("Supremo") && (height == 350 || height == 500 || height == 800)) ||
                            (model.contains("Alum") && (height == 200 || height == 350 || height == 500));
                })
                .collect(Collectors.toMap(
                        r -> r.getModel() + "_" + r.getCenterDistance(),
                        r -> r,
                        (r1, r2) -> r1
                ))
                .values().stream()
                .sorted(Comparator.comparingDouble(Radiator::getHeatOutput).reversed())
                .collect(Collectors.toList());
    }

    private void processOrder(long chatId, UserFilterState state) {
        try {
            // Формируем текст заказа
            StringBuilder orderText = new StringBuilder("📦 Ваш заказ:\n\n");

            double totalPrice = 0;
            for (RadiatorSelection selection : state.getSelectedRadiators()) {
                Radiator radiator = selection.getRadiator();
                int quantity = selection.getQuantity();
                double itemTotal = radiator.getPrice() * quantity;
                totalPrice += itemTotal;

                orderText.append(radiator.toString())
                        .append("\n" + "- Кол-во: ").append(quantity).append(" шт.\n");

            }


            if (state.getComment() != null && !state.getComment().isEmpty()) {
                orderText.append("\n" + "💬 Комментарий: " + "\n").append(state.getComment()).append("\n\n");
            }

//            orderText.append("💰 Итого: ").append(totalPrice).append(" руб.\n\n");
            orderText.append("\n" + "✅ Заказ принят в обработку!\n");
            orderText.append("С вами свяжется менеджер для уточнения деталей.");

            // Отправляем заказ
            SendMessage message = new SendMessage();
            message.setChatId(chatId);
            message.setText(orderText.toString());
            execute(message);


        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }


    private void sendFilterQuestion(long chatId, String filterType, String questionText) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText(questionText);

        InlineKeyboardMarkup markup = createKeyboard(filterType);

        if ("model".equals(filterType)) {
            List<List<InlineKeyboardButton>> keyboard = markup.getKeyboard();

            List<InlineKeyboardButton> calculatorRow = new ArrayList<>();
            InlineKeyboardButton calculatorButton = new InlineKeyboardButton();
            calculatorButton.setText("🧮 Рассчитать мощность");
            calculatorButton.setCallbackData("calculator:start");
            calculatorRow.add(calculatorButton);

            keyboard.add(calculatorRow);
            markup.setKeyboard(keyboard);
        }

        message.setReplyMarkup(markup);
        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }


    }

    private void sendEmptyResults(long chatId, long messageId) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);
        message.setText("❌ К сожалению, по вашему запросу ничего не найдено.\n\nПопробуйте изменить параметры поиска.");

        // Кнопка для начала заново
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        List<InlineKeyboardButton> row = new ArrayList<>();

        InlineKeyboardButton restartButton = new InlineKeyboardButton();
        restartButton.setText("🔄 Начать заново");
        restartButton.setCallbackData("restart");
        row.add(restartButton);
        rows.add(row);

        markup.setKeyboard(rows);
        message.setReplyMarkup(markup);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private void editFilterQuestion(long chatId, long messageId, String filterType, String questionText) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);
        message.setText(questionText);


        message.setReplyMarkup(createKeyboard(filterType));
        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private void showResults(long chatId, long messageId) {
        UserFilterState state = userStates.get(chatId);
        Map<String, String> filters = state.getFilters();

        // Фильтруем список радиаторов
        List<Radiator> filteredRadiators = allRadiators.stream()
                .filter(r -> filters.get("model") == null || r.getModel().equals(filters.get("model")))
                .filter(r -> filters.get("connection") == null || r.getConnection().equals(filters.get("connection")))
                .filter(r -> filters.get("sections") == null || r.getSections() == Integer.parseInt(filters.get("sections")))
                .filter(r -> filters.get("centerDistance") == null || r.getCenterDistance() == Integer.parseInt(filters.get("centerDistance")))
                .filter(r -> filters.get("color") == null || r.getColor().equals(filters.get("color")))

                .collect(Collectors.toList());
        if (filteredRadiators.isEmpty()) {
            sendEmptyResults(chatId, messageId);
            return;
        }

        // Если нашли только один вариант, сразу предлагаем выбрать количество
        if (filteredRadiators.size() == 1) {
            Radiator radiator = filteredRadiators.get(0);
            askForQuantity(chatId, messageId, radiator, radiator.getSections(), "filter");
        } else {
            // Если несколько вариантов, показываем список для выбора
            showRadiatorSelection(chatId, messageId, filteredRadiators);
        }


    }

    private void showRadiatorSelection(long chatId, long messageId, List<Radiator> radiators) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);

        StringBuilder text = new StringBuilder("🔍 Найдено несколько вариантов:\n\n");

        for (int i = 0; i < radiators.size(); i++) {
            text.append((i + 1)).append(". ").append(radiators.get(i).toString()).append("\n\n");
        }
        text.append("Выберите подходящий вариант:");

        message.setText(text.toString());

        // Создаем кнопки для выбора радиатора
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        for (int i = 0; i < radiators.size(); i++) {
            List<InlineKeyboardButton> row = new ArrayList<>();
            InlineKeyboardButton button = new InlineKeyboardButton();
            button.setText("Вариант " + (i + 1));
            button.setCallbackData("select_radiator:" + i); // сохраняем индекс
            row.add(button);
            rows.add(row);
        }

        markup.setKeyboard(rows);
        message.setReplyMarkup(markup);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }


    private void askForQuantity(long chatId, long messageId, Radiator radiator, int sections, String source) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);
        message.setText("Вы выбрали:\n" + radiator.toString() +
                "\n\nКоличество секций: " + sections +
                "\n\nУкажите количество радиаторов:");

        // остальной код остаётся как у тебя...


        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        // В цикле создания кнопок с количеством:
        for (int i = 1; i <= 10; i++) {
            List<InlineKeyboardButton> row = new ArrayList<>();
            InlineKeyboardButton button = new InlineKeyboardButton();
            button.setText(String.valueOf(i));
            // ИЗМЕНИТЕ НА:
            button.setCallbackData("select_radiator:" + radiator.getId() + ":" + i + ":" + sections);
            row.add(button);
            rows.add(row);
        }

        // Кнопка "Другое количество"
        List<InlineKeyboardButton> customRow = new ArrayList<>();
        InlineKeyboardButton customButton = new InlineKeyboardButton();
        customButton.setText("Другое количество");
        customButton.setCallbackData("custom_quantity:" + radiator.getId() + ":" + sections);
        customRow.add(customButton);
        rows.add(customRow);

        markup.setKeyboard(rows);
        message.setReplyMarkup(markup);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private InlineKeyboardMarkup createKeyboard(String filterType) {
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        List<InlineKeyboardButton> row = new ArrayList<>();

        List<String> options = getOptionsForFilter(filterType);
        for (String option : options) {
            InlineKeyboardButton button = new InlineKeyboardButton();
            button.setText(option);
            button.setCallbackData(filterType + ":" + option);
            row.add(button);
            if (row.size() == 2) { // делаем по 2 кнопки в ряд
                rows.add(row);
                row = new ArrayList<>();
            }
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }

        // Добавляем кнопку "Показать результат" ко всем, кроме первого шага
        if (!"model".equals(filterType)) {
            List<InlineKeyboardButton> resultRow = new ArrayList<>();
            InlineKeyboardButton showResultsButton = new InlineKeyboardButton();
            showResultsButton.setText("✅ Показать результат");
            showResultsButton.setCallbackData("show_results:now");
            resultRow.add(showResultsButton);
            rows.add(resultRow);
        }

        markup.setKeyboard(rows);
        return markup;
    }

    private String getNextFilter(String currentFilter) {
        switch (currentFilter) {
            case "model":
                return "connection";
            case "connection":
                return "sections";
            case "sections":
                return "centerDistance";// Добавьте сюда остальные фильтры по аналогии
            case "centerDistance":
                return "color";

            // ...
            default:
                return null; // Нет следующего шага
        }
    }

    private String getFilterName(String filterType) {
        switch (filterType) {
            case "model":
                return "модель";
            case "connection":
                return "тип подключения";
            case "sections":
                return "количество секций";
            case "height":
                return "высоту";
            case "centerDistance":
                return "Межосевое расстояние";
            case "color":
                return "Цвет";


            default:
                return "";
        }
    }

    private List<String> getOptionsForFilter(String filterType) {
        // Эти списки должны быть динамическими в реальном приложении
        switch (filterType) {
            case "model":
                return Arrays.asList("Alum", "ALP", "Monolit", "Supremo", "EcoBuild", "Base", "Tubog");
            case "connection":
                return Arrays.asList("боковое", "нижнее левое", "нижнее правое",
                        "нижнее одност.", "нижнее разност.", "нижнее центральное",
                        "нижнее одност.(Клапан)", "нижнее разност.(клапан)");
            case "sections":
                return Arrays.asList("4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18", "20",
                        "22", "24", "26", "28", "30", "32", "36", "38", "40", "50");

            case "centerDistance":
                return Arrays.asList("200", "300", "350", "500", "800", "1135", "1735", "2335");

            case "color":
                return Arrays.asList("Белый", "Айвори", "Антрацит", "Бежевый",
                        "Бордо", "Кремово-белый", "Кремово-белый", "Титан",
                        "Рубиново-красный", "Сапфир", "Светло-серый", "Сепия коричневый",
                        "Телегрей 4", "Черный янтарь", "Шоколадно-коричневый");
            // Добавьте сюда другие опции
            default:
                return Collections.emptyList();
        }
    }


    private double calculateHeatOutput(String type, int height) {

        // Ваши данные по мощности секций
        if (type.contains("Base")) {
            if (height == 200) return 100;
            if (height == 350) return 139;
            if (height == 500) return 197;
        }
        if (type.contains("Monolit")) {
            if (height == 300) return 124;
            if (height == 350) return 138;
            if (height == 500) return 191;
        }
        if (type.contains("Supremo")) {
            if (height == 350) return 150;
            if (height == 500) return 202;
            if (height == 800) return 294;
        }
        if (type.contains("Alum")) {
            if (height == 200) return 99;
            if (height == 350) return 137;
            if (height == 500) return 186;
        }
        return 150; // значение по умолчанию
    }

    private String extractType(String model) {
        if (model.contains("Base")) return "Base";
        if (model.contains("Monolit")) return "Monolit";
        if (model.contains("Supremo")) return "Supremo";
        if (model.contains("Alum")) return "Alum";
        return model;
    }

    private void showFinalSelection(long chatId, long messageId, UserFilterState state) {
        EditMessageText message = new EditMessageText();
        message.setChatId(chatId);
        message.setMessageId((int) messageId);

        StringBuilder text = new StringBuilder("📦 Ваш заказ:\n\n");

        double totalPrice = 0;
        for (RadiatorSelection selection : state.getSelectedRadiators()) {
            Radiator radiator = selection.getRadiator();
            int quantity = selection.getQuantity();
            double itemTotal = radiator.getPrice() * quantity;
            totalPrice += itemTotal;

            text.append(radiator.toString())
                    .append("\n" + "- Кол-во × ").append(quantity)
                    .append(" = ").append(itemTotal).append(" руб.\n\n");

        }

        text.append("💰 Общая сумма: ").append(totalPrice).append(" руб.\n\n");
        text.append("\n" + "Выберите действие:");

        message.setText(text.toString());

        // Кнопки для действий
        InlineKeyboardMarkup markup = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        // Кнопка "Добавить еще радиатор"
        List<InlineKeyboardButton> addRow = new ArrayList<>();
        InlineKeyboardButton addButton = new InlineKeyboardButton();
        addButton.setText("➕ Добавить еще радиатор");
        addButton.setCallbackData("add_another");
        addRow.add(addButton);
        rows.add(addRow);

        // После кнопки "Добавить еще радиатор" и перед "Оформить заказ"
        List<InlineKeyboardButton> infoRow = new ArrayList<>();
        InlineKeyboardButton infoButton = new InlineKeyboardButton();
        infoButton.setText("💬 Дополнительная информация" + "\n");
        infoButton.setCallbackData("add_comment");
        infoRow.add(infoButton);
        rows.add(infoRow);

        // Кнопка "Оформить заказ"
        List<InlineKeyboardButton> orderRow = new ArrayList<>();
        InlineKeyboardButton orderButton = new InlineKeyboardButton();
        orderButton.setText("✅ Оформить заказ");
        orderButton.setCallbackData("place_order");
        orderRow.add(orderButton);
        rows.add(orderRow);

        // Кнопка "Начать заново"
        List<InlineKeyboardButton> restartRow = new ArrayList<>();
        InlineKeyboardButton restartButton = new InlineKeyboardButton();
        restartButton.setText("🔄 Начать заново");
        restartButton.setCallbackData("restart");
        restartRow.add(restartButton);
        rows.add(restartRow);

        markup.setKeyboard(rows);
        message.setReplyMarkup(markup);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    private double calculatePrice(String model, String connection, int sections, int height, String color) {
        double price = 0.0;

        boolean isColored = !color.equals("Белый") && !color.equals("Кремово-белый");

        // Расчет для модели Base
        if (model.equals("Base")) {
            if (connection.equals("боковое")) {
                switch (height) {
                    case 200:
                        price = 1100 * sections;
                        break;
                    case 350:
                        price = 1120 * sections;
                        break;
                    case 500:
                        price = 1140 * sections;
                        break;
                    default:
                        price = 1100 * sections;
                }
            } else if (connection.equals("нижнее левое") || connection.equals("нижнее правое")) {
                switch (height) {
                    case 200:
                        if (sections == 4) price = 6530;
                        else price = 6530 + (1100 * (sections - 4));
                        break;
                    case 350:
                        if (sections == 4) price = 6610;
                        else price = 6610 + (1120 * (sections - 4));
                        break;
                    case 500:
                        if (sections == 4) price = 6690;
                        else price = 6690 + (1140 * (sections - 4));
                        break;
                    default:
                        price = 1100 * sections;
                }
            }
        }

        // Расчет для модели Monolit
        else if (model.equals("Monolit")) {
            // Обычные радиаторы (не цветные)
            if (!isColored) {
                if (connection.equals("боковое")) {
                    double priceIncreasePercent = 23.21; // % надбавки для 15+ секций

                    switch (height) {
                        case 300:
                            if (sections <= 14) {
                                price = 1320 * sections;
                            } else {
                                int basePrice14 = 1320 * 14; // 18480
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 4290

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 22770
                                } else {
                                    double newSectionPrice = 1320 * (1 + priceIncreasePercent / 100); // 1626
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 350:
                            if (sections <= 14) {
                                price = 1340 * sections;
                            } else {
                                int basePrice14 = 1340 * 14; // 18760
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 4355

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 23115
                                } else {
                                    double newSectionPrice = 1340 * (1 + priceIncreasePercent / 100); // 1651
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 500:
                            if (sections <= 14) {
                                price = 1360 * sections;
                            } else {
                                int basePrice14 = 1360 * 14; // 19040
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 4420

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 23460
                                } else {
                                    double newSectionPrice = 1360 * (1 + priceIncreasePercent / 100); // 1676
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;
                    }

                } else if (connection.equals("нижнее левое") || connection.equals("нижнее правое")) {
                    double sectionPriceIncreasePercent = 15.00;

                    switch (height) {
                        case 300:
                            double priceIncreasePercent300 = 20.54;
                            if (sections <= 14) {
                                if (sections == 4) price = 7690;
                                else if (sections > 4) price = 7690 + (1320 * (sections - 4));
                                else price = 1320 * sections + 2410;
                            } else {
                                int basePrice14 = 7690 + (1320 * 10); // 20890
                                double priceIncrease = basePrice14 * priceIncreasePercent300 / 100;
                                double newSectionPrice = 1320 * (1 + sectionPriceIncreasePercent / 100);

                                // Единая логика для всех высот
                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease);
                                } else {
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 350:
                            double priceIncreasePercent350 = 20.57;
                            if (sections <= 14) {
                                if (sections == 4) price = 7770;
                                else if (sections > 4) price = 7770 + (1340 * (sections - 4));
                                else price = 1340 * sections + 2410;
                            } else {
                                int basePrice14 = 7770 + (1340 * 10); // 21170
                                double priceIncrease = basePrice14 * priceIncreasePercent350 / 100;
                                double newSectionPrice = 1340 * (1 + sectionPriceIncreasePercent / 100);

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease);
                                } else {
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 500:
                            double priceIncreasePercent500 = 20.61;
                            if (sections <= 14) {
                                if (sections == 4) price = 7850;
                                else if (sections > 4) price = 7850 + (1360 * (sections - 4));
                                else price = 1360 * sections + 2410;
                            } else {
                                int basePrice14 = 7850 + (1360 * 10); // 21450
                                double priceIncrease = basePrice14 * priceIncreasePercent500 / 100;
                                double newSectionPrice = 1360 * (1 + sectionPriceIncreasePercent / 100);

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 25870
                                } else {
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;
                    }
                }
            }


            // Цветные радиаторы      --------------------------Надо скорректировать цены на цветные Монолиты---------


            else if (model.equals("Monolit") && isColored) {
                if (connection.equals("боковое")) {
                    double priceIncreasePercent = 23.21;

                    switch (height) {
                        case 300:
                            if (sections <= 14) {
                                price = 1780 * sections + 1840; // цвет +1840
                            } else {
                                int basePrice14 = (1780 * 14) + 1840; // 26700
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 6197

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 32897
                                } else {
                                    double newSectionPrice = 1780 * (1 + priceIncreasePercent / 100); // 2193
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 350:
                            if (sections <= 14) {
                                price = 1800 * sections + 1840; // цвет +1840
                            } else {
                                int basePrice14 = (1800 * 14) + 1840; // 27040
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 6277

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 33317
                                } else {
                                    double newSectionPrice = 1800 * (1 + priceIncreasePercent / 100); // 2218
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 500:
                            if (sections <= 14) {
                                price = 1820 * sections + 1840; // цвет +1840
                            } else {
                                int basePrice14 = (1820 * 14) + 1840; // 27380
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 6355

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 33735
                                } else {
                                    double newSectionPrice = 1820 * (1 + priceIncreasePercent / 100); // 2242
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;
                    }
                } else if (connection.equals("нижнее левое") || connection.equals("нижнее правое")) {
                    double priceIncreasePercent = 23.21;

                    switch (height) {
                        case 300:
                            if (sections <= 14) {
                                if (sections == 4) price = 9530;
                                else if (sections > 4) price = 9530 + (1780 * (sections - 4));
                                else price = 1780 * sections + 2410 + 1840; // база + нижнее + цвет
                            } else {
                                int basePrice14 = 9530 + (1780 * 10); // 22730
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 5276

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 28006
                                } else {
                                    double newSectionPrice = 1780 * (1 + priceIncreasePercent / 100); // 1626
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 350:
                            if (sections <= 14) {


                                if (sections == 4) price = 9610;
                                else if (sections > 4) price = 9610 + (1800 * (sections - 4));
                                else price = 1800 * sections + 2410 + 1840;
                            } else {
                                int basePrice14 = 9610 + (1800 * 10); // 23010
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 5341

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 28351
                                } else {
                                    double newSectionPrice = 1800 * (1 + priceIncreasePercent / 100); // 1651
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;

                        case 500:
                            if (sections <= 14) {
                                if (sections == 4) price = 9690;
                                else if (sections > 4) price = 9690 + (1820 * (sections - 4));
                                else price = 1820 * sections + 2410 + 1840;
                            } else {
                                int basePrice14 = 9690 + (1820 * 10); // 23290
                                double priceIncrease = basePrice14 * priceIncreasePercent / 100; // 5406

                                if (sections == 15) {
                                    price = (int) (basePrice14 + priceIncrease); // 28696
                                } else {
                                    double newSectionPrice = 1820 * (1 + priceIncreasePercent / 100); // 1676
                                    int price15 = (int) (basePrice14 + priceIncrease);
                                    price = (int) (price15 + (newSectionPrice * (sections - 15)));
                                }
                            }
                            break;
                    }
                }
            }
        }
        // Расчет для модели Supremo
        else if (model.equals("Supremo")) {
            if (connection.equals("нижнее левое") || connection.equals("нижнее правое")) {
                if (isColored) {
                    switch (height) {
                        case 350:
                            if (sections == 4) price = 11690;
                            else price = 11690 + (1860 * (sections - 4));
                            break;
                        case 500:
                            if (sections == 4) price = 11770;
                            else price = 11770 + (1880 * (sections - 4));
                            break;
                        case 800:
                            if (sections == 4) price = 17050;
                            else price = 17050 + (2400 * (sections - 4));
                            break;
                        default:
                            price = 1860 * sections;
                    }
                } else {
                    switch (height) {
                        case 350:
                            if (sections == 4) price = 9850;
                            else price = 9850 + (1860 * (sections - 4));
                            break;
                        case 500:
                            if (sections == 4) price = 9930;
                            else price = 9930 + (1880 * (sections - 4));
                            break;
                        case 800:
                            if (sections == 4) price = 12010;
                            else price = 12010 + (2400 * (sections - 4));
                            break;
                        default:
                            price = 1860 * sections;
                    }
                }
            } else {
                if (isColored) {
                    switch (height) {
                        case 350:
                            if (sections == 4) price = 9280;
                            else price = 9280 + (1860 * (sections - 4));
                            break;
                        case 500:
                            if (sections == 4) price = 9360;
                            else price = 9360 + (1880 * (sections - 4));
                            break;
                        case 800:
                            if (sections == 4) price = 10980;
                            else price = 10980 + (2400 * (sections - 4));
                            break;
                        default:
                            price = 1860 * sections;
                    }
                } else {
                    switch (height) {
                        case 350:
                            price = 1860 * sections;
                            break;
                        case 500:
                            price = 1880 * sections;
                            break;
                        case 800:
                            price = 2400 * sections;
                            break;
                        default:
                            price = 1860 * sections;
                    }
                }
            }
        }
        // Для остальных моделей используем базовый расчет
        else {
            price = 1000 * sections; // базовая цена для неизвестных моделей
        }

        return Math.round(price * 100.0) / 100.0;
    }

    private void initializeRadiators() {
        String[] types = {"Alum", "ALP", "Monolit", "Supremo", "EcoBuild", "Base", "Tubog"};
        String[] connections = {"боковое", "нижнее левое", "нижнее правое",
                "нижнее одност.", "нижнее разност.", "нижнее центральное",
                "нижнее одност.(Клапан)", "нижнее разност.(клапан)"};
        int[] centerDistance = {200, 250, 300, 350, 500, 800, 1135, 1735, 2335};
        String[] color = {"Белый", "Айвори", "Антрацит", "Бежевый", "Бордо", "Кремово-белый", "Титан",
                "Рубиново-красный", "Сапфир", "Светло-серый", "Сепия коричневый", "Телегрей 4", "Черный янтарь", "Шоколадно-коричневый"};
        int maxSections = 50;

        int id = 1;

        for (String type : types) {
            for (String connection : connections) {
                for (int height : centerDistance) {
                    for (String col : color) {
                        for (int sections = 4; sections <= maxSections; sections++) {
                            double price = calculatePrice(type, connection, sections, height, col);
                            double heatOutput = calculateHeatOutput(type, height);
                            allRadiators.add(new Radiator(
                                    type,           // model
                                    connection,     // connection
                                    sections,       // sections
                                    height,         // centerDistance
                                    String.valueOf(id++), // id
                                    "1",            // type (заменил число на строку)
                                    col,            // color
                                    LocalDateTime.now(), // orderTime
                                    price,           // price
                                    heatOutput
                            ));
                        }
                    }
                }
            }
        }
    }
}
