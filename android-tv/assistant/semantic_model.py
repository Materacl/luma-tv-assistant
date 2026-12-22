"""Package the case-sensitive RuBERT-tiny2 encoder. No Python on the TV."""
import hashlib
from pathlib import Path
import sys
import tempfile

VOCAB = ('https://huggingface.co/cointegrated/rubert-tiny2/resolve/'
         'e8ed3b0c8bbf4fb6984c3de043bf7d2f4e5969ae/vocab.txt')
ENCODER = ('https://huggingface.co/fissium/rubert-tiny2/resolve/'
           'c4a01725ad1774800510df0db29e662d8a573f00/model.onnx')
VOCAB_SHA = 'f056a69b097422652053bf87565c35543e5d81540ca4b7dddd28de4157a969e0'
ENCODER_SHA = '96fdb44dbc77f3accf9527d6615983b92e53546f94db02255e3872f74a4c4088'
PACKED_SHA = '6f63ee4ca94e889d8bc37fffbf173b0be9c7ff0c15ab90cdb7c610860c6b65af'


def pack(src, out):
    """Gather before dequantization. Only the current tokens expand to float32."""
    import numpy as np
    import onnx
    from onnx import helper, numpy_helper
    model = onnx.load(src, load_external_data=False)
    graph = model.graph
    assert [i.name for i in graph.input] == ['input_ids', 'attention_mask']
    assert [o.name for o in graph.output] == ['token_embeddings', 'sentence_embedding']
    del graph.output[0]
    table, = [v for v in graph.initializer if v.name.endswith('word_embeddings.weight')]
    row = numpy_helper.to_array(table)
    assert row.shape == (83828, 312)
    scale = np.maximum(np.max(np.abs(row), axis=1, keepdims=True), 1e-8) / np.float32(127)
    quant = np.rint(row / scale).clip(-127, 127).astype(np.int8)
    table.CopyFrom(numpy_helper.from_array(quant, table.name))
    graph.initializer.append(numpy_helper.from_array(scale, 'luma_scales'))
    i, = [i for i, n in enumerate(graph.node) if n.input and n.input[0] == table.name]
    gather = graph.node[i]
    assert gather.op_type == 'Gather' and gather.input[1] == 'input_ids'
    result = gather.output[0]
    gather.output[0] = 'luma_bytes'
    graph.node.insert(i + 1, helper.make_node('Gather', ['luma_scales', 'input_ids'], ['luma_scale']))
    graph.node.insert(i + 2, helper.make_node('Cast', ['luma_bytes'], ['luma_float'], to=onnx.TensorProto.FLOAT))
    graph.node.insert(i + 3, helper.make_node('Mul', ['luma_float', 'luma_scale'], [result]))
    onnx.checker.check_model(model)
    onnx.save(model, out)


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def assets(deps, verified):
    vocab = verified(VOCAB, VOCAB_SHA, filename='rubert-tiny2-vocab.txt')
    out = deps / 'rubert-tiny2-q8-v1.onnx'
    if not out.exists() or digest(out) != PACKED_SHA:
        src = verified(ENCODER, ENCODER_SHA, filename='rubert-tiny2.onnx')
        sys.path.insert(0, str(deps / 'semantic-build'))
        with tempfile.TemporaryDirectory(dir=deps) as tmp:
            dst = Path(tmp) / out.name
            pack(src, dst)
            if digest(dst) != PACKED_SHA:
                raise RuntimeError('Unexpected packaged RuBERT model. Check the version pins in README.md')
            dst.replace(out)
    return vocab, out
