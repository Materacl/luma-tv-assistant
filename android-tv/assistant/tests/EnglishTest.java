package io.github.materacl.luma;

import java.util.List;

/** English introductions and conversation boundaries. */
public final class EnglishTest {
    public static void main(String[] args) {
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
        System.out.println("English profiles and memory OK");
    }
}
