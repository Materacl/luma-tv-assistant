package io.github.materacl.luma;

import java.util.List;
import java.util.Map;

/** English commands, introductions and boundaries used by both speech paths. */
public final class EnglishTest {
    public static void main(String[] args) {
        Map<String,String> commands = Map.ofEntries(
            Map.entry("Luma, please pause the video.", "pause"), Map.entry("Resume", "play"),
            Map.entry("Can you turn down the volume?", "quieter"), Map.entry("Volume up", "louder"),
            Map.entry("Open YouTube","youtube"), Map.entry("Open you tube","youtube"),
            Map.entry("Go home","home"), Map.entry("Move left","left"), Map.entry("Go back","back"),
            Map.entry("Next episode","next"), Map.entry("Previous track","previous"),
            Map.entry("What time is it?", "time"), Map.entry("What day is it?", "date"),
            Map.entry("Mute","mute"), Map.entry("Unmute","unmute"), Map.entry("Open TV settings","settings"),
            Map.entry("Play my playlist",""), Map.entry("Do not pause",""));
        commands.forEach((phrase,action)->{assert Commands.parse(phrase).equals(action):phrase;});
        assert "pause".equals(Commands.parse(Commands.resolveRetry("past the video","pause the video")));
        assert "unmute".equals(Commands.parse(Commands.resolveRetry("on mute","un mute")));
        assert "luma pause".equals(Commands.resolveRetry("luma pass","luma pause"));
        assert Commands.resolveRetry("pass","play").equals("pass");
        assert Commands.resolveRetry("past the video","[unk] pause").equals("past the video");
        for(String text:List.of("do not pause", "never pass", "pass the salt", "my name is Alex",
                "cancel", "play video", "what did they say", "do not pass the video"))
            assert Commands.resolveRetry(text,"pause").equals(text);
        assert "".equals(People.setupName("Luma, remember me"));
        assert "Alex".equals(People.setupName("Remember me, my name is Alex"));
        assert "".equals(People.setupName("Create a Luma profile"));
        assert People.setupName("Remember that I like jazz")==null;
        People.NamedSession who=new People.NamedSession();
        List<String> users=List.of("Alex","Mira");
        for(String intro:List.of("I’m Alex","It’s me, Alex.","My name is Alex","Hi Luma, I am Alex, play some music")){
            assert who.introduce(intro,users):intro;
            assert "Alex".equals(who.selected());
        }
        assert !who.introduce("Play a video by Mira",users);
        assert !who.introduce("I'm watching Mira",users);
        assert !who.introduce("Switch to Mira on YouTube",users);
        assert "Alex".equals(who.selected());
        assert who.introduce("No, I'm Mira",users)&&"Mira".equals(who.selected());
        assert YouTubeProfiles.safeRequest("Switch YouTube profiles",false);
        assert YouTubeProfiles.matches("Use the second profile","Mira",users);
        assert !YouTubeProfiles.safeRequest("Add a YouTube account",false);
        assert !YouTubeProfiles.playback("Resume the video");
        assert !Navigation.soundRequested("Do not listen to the audio");
        assert Navigation.soundRequested("What did they just say?");
        assert Navigation.cancel("Luma, stop.");
        Recall memory=new Recall();
        assert memory.learn("I love jazz.");
        assert !memory.learn("I love rock, don't remember this.");
        assert memory.save("Remember that I like quiet music","I like quiet music");
        assert !memory.save("Never remember my password","my password");
        assert !Recall.authorizedClear("Don't forget everything");
        assert memory.remove("Forget jazz","jazz");
        assert RecallSearch.browse("What do you remember about me?");
        assert Recall.authorizedClear("Forget everything");
        System.out.println("English commands, profiles and memory OK");
    }
}
