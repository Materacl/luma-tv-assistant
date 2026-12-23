package io.github.materacl.luma;

import static io.github.materacl.luma.Shortcut.Result.*;

final class ShortcutTest {
    public static void main(String[] args) {
        for(int code:new int[]{183,186,172,142,203,290,85})assert Shortcut.allowed(code);
        // Typing, Home, Back, volume, power, D-pad, Enter, gamepad A, voice and system keys.
        for(int code:new int[]{0,3,4,5,8,19,20,21,22,23,24,25,26,29,66,96,164,171,219,223,231})
            assert !Shortcut.allowed(code);
        assert Shortcut.label(183).equals("Red");
        assert Shortcut.label(131).equals("F1");
        assert Shortcut.label(142).equals("F12");
        Shortcut.AssistantButton button=new Shortcut.AssistantButton();
        assert button.press(0,true,false)==Shortcut.Activation.START;
        assert button.press(160,true,true)==Shortcut.Activation.DUPLICATE;
        assert button.press(650,true,true)==Shortcut.Activation.STOP;
        assert button.press(720,true,false)==Shortcut.Activation.DUPLICATE;
        assert button.press(1500,true,false)==Shortcut.Activation.START;
        assert button.press(1520,false,true)==Shortcut.Activation.STOP;
        assert button.press(1700,false,false)==Shortcut.Activation.START;
        assert button.press(2100,true,true)==Shortcut.Activation.STOP;
        Shortcut s=new Shortcut();
        int key=183;
        assert s.event(key,true,false,true,false,0)==PASS;
        assert s.event(key,true,false,false,true,0)==PASS;
        assert s.event(key,true,false,true,true,0)==PICK;
        assert s.event(key,true,true,true,false,key)==CONSUME;
        assert s.event(key,false,false,false,false,key)==CONSUME;
        assert s.event(key,true,false,true,false,key)==LAUNCH;
        assert s.event(key,true,true,true,false,key)==CONSUME;
        assert s.event(key+1,true,false,true,false,key)==PASS;
        assert s.event(key,false,false,true,false,key)==CONSUME;
        assert s.event(key,true,false,false,false,key)==PASS;
        assert s.event(key,true,false,true,false,0)==PASS;
        System.out.println("Optional remote shortcut, reserved keys, repeats and reset OK");
    }
}
