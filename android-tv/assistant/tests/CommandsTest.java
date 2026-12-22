package io.github.materacl.luma;

final class CommandsTest {
    public static void main(String[] args) {
        assert Commands.parse("Открой Кино Поиск!").equals("kinopoisk");
        assert Commands.parse("Пожалуйста, сделай   тише").equals("quieter");
        assert Commands.parse("громче").equals("louder");
        assert Commands.parse("Поставь на паузу").equals("pause");
        assert Commands.parse("включи звук").equals("unmute");
        assert Commands.parse("Который час?").equals("time");
        assert Commands.parse("не открывай ютуб").isEmpty();
        assert Commands.parse("сделай громче и купи фильм").isEmpty();
        assert Commands.parse("выключи телевизор").isEmpty();
        assert Commands.parse("сброс настроек").isEmpty();
        assert Commands.parse("").isEmpty();
        System.out.println("Local commands OK");
    }
}
