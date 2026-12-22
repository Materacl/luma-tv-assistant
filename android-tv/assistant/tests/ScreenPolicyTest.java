package io.github.materacl.luma;
public final class ScreenPolicyTest {
    public static void main(String[] args){
        assert ScreenPolicy.APPS.contains("com.google.android.youtube.tv");
        for(String pkg:new String[]{"com.android.settings","com.android.permissioncontroller","com.android.systemui",
                "org.mozilla.tv.firefox","org.example.reader","io.github.materacl.luma","com.google.android.youtube.tv.other"})
            assert !ScreenPolicy.APPS.contains(pkg);
        assert ScreenPolicy.validText("Рождественская музыка 2026 🎄 #1");
        assert !ScreenPolicy.validText("");
        assert !ScreenPolicy.validText("abc\nsend");
        assert !ScreenPolicy.validText("Привет\u202eabc");
        assert !ScreenPolicy.validText("x".repeat(241));
        for(String data:new String[]{"user@example.org","Пароль","Введите ПИН-код","Код подтверждения",
                "Оплата","Введите код","Credit card","1111 2222 3333 4444","https://example.org/a"})
            assert ScreenPolicy.sensitive(data):data;
        assert ScreenPolicy.restricted("Подписаться");
        assert ScreenPolicy.restricted("Удалить аккаунт");
        assert !ScreenPolicy.restricted("Топ 50 рождественских песен");
        assert ScreenPolicy.label("A\n B").equals("A B");
        String editor="android.widget.EditText";
        assert ScreenPolicy.selectToEdit(editor,true,true,false,true);
        assert !ScreenPolicy.selectToEdit(editor,true,true,true,true);
        assert !ScreenPolicy.selectToEdit(editor,true,true,false,false);
        assert !ScreenPolicy.selectToEdit(editor,true,false,false,true);
        assert !ScreenPolicy.selectToEdit(editor,false,true,false,true);
        assert !ScreenPolicy.selectToEdit("android.widget.Button",true,true,false,true);
        int[] pixels=new int[100];
        java.util.Arrays.fill(pixels,0xff101010);
        assert new FrameCheck(pixels).blank;
        java.util.Arrays.fill(pixels,0xff818181);
        FrameCheck page=new FrameCheck(pixels);
        assert !page.blank;
        pixels[0]=0;
        assert page.matches(new FrameCheck(pixels));
        java.util.Arrays.fill(pixels,0xffdddddd);
        assert !page.matches(new FrameCheck(pixels));
        System.out.println("Screen policy and frame checks OK");
    }
}
