package io.github.materacl.luma;
public final class ConversationTest {
    public static void main(String[] args) {
        Conversation c=new Conversation(0);
        for(int t=0;t<=100000;t+=5000){
            c.input("Говорю",t,t+800,t);
            assert c.remaining(t+4000)>0;
        }
        c.output(100400,100400);
        c.input(" слово",100840,101000,100540);
        assert !c.fresh&&!c.interrupt;
        c.input(".",100300,100360,100500);
        assert !c.fresh&&!c.interrupt;
        c.input("стоп",102000,102300,102400);
        assert c.interrupt;
        c.output(103000,103000);
        assert c.remaining(117999)==1 && c.remaining(118000)==0;
        c=new Conversation(0);
        for(int t=0;t<=15000;t+=40)c.mic(0,t);
        assert c.remaining(15000)==0;
        c=new Conversation(0);
        c.input("Посоветуй",1000,1200,1760);
        c.input(" десерт",2800,3200,3840);
        c.output(3400,3900);
        c.input(" который",3800,4000,4520,true);
        assert c.interrupt&&!c.fresh;
        c.output(4400,4540);
        c.input(" мне",4600,4800,5320,true);
        assert c.interrupt&&!c.fresh;
        c.input(" понравится",5400,5600,6040,true);
        assert !c.fresh;
        c.input("Другой",6800,7000,7600,true);
        assert c.fresh;
        c.output(7200,7800);
        c.input("Слушай",7600,7800,8400,false);
        assert c.fresh&&c.interrupt;
        System.out.println("Conversation tests OK");
    }
}
