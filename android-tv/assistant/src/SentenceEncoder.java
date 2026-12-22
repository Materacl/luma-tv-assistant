package io.github.materacl.luma;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import ai.onnxruntime.*;
import java.io.FileInputStream;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.*;

/** One CPU session, used exclusively by the memory worker. Nothing is downloaded at runtime. */
final class SentenceEncoder {
    private final OrtEnvironment env;
    private final OrtSession engine;
    private final WordPiece vocab;
    SentenceEncoder(Context app)throws Exception{
        vocab=new WordPiece(app.getAssets().open("ru-vocab.txt"));
        env=OrtEnvironment.getEnvironment();
        try(AssetFileDescriptor fd=app.getAssets().openFd("ru-sentence.onnx");
            FileInputStream stream=fd.createInputStream();
            OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.setMemoryPatternOptimization(false);
            options.setCPUArenaAllocator(false);
            options.addConfigEntry("session.intra_op.allow_spinning","0");
            ByteBuffer weights=stream.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength());
            engine=env.createSession(weights,options);
        }
    }
    void close(){try{engine.close();}catch(Exception ignored){}}
    byte[] encode(String text)throws Exception{
        long[] ids=vocab.encode(text),mask=new long[ids.length],shape={1,ids.length};
        Arrays.fill(mask,1);
        try(OnnxTensor tokens=OnnxTensor.createTensor(env,LongBuffer.wrap(ids),shape);
            OnnxTensor attention=OnnxTensor.createTensor(env,LongBuffer.wrap(mask),shape);
            OrtSession.Result result=engine.run(Map.of("input_ids",tokens,"attention_mask",attention))){
            float[] embedding=((float[][])result.get(0).getValue())[0];
            return RecallSearch.compress(embedding);
        }finally{Arrays.fill(ids,0);}
    }
}
