package fr.portfolio.bloom.search;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Reads a question and a text together and says how well the text answers it, from 0 to 1. More precise than
 * comparing two vectors computed separately, but slower: it only sorts the few candidates already found.
 * The model (mmarco-mMiniLMv2, multilingual, Apache 2.0) runs locally.
 */
class Reranker implements AutoCloseable {

	private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

	private final HuggingFaceTokenizer tokenizer;

	private final OrtSession session;

	Reranker(Path tokenizerFile, Path modelFile) throws IOException, OrtException {
		this.tokenizer = HuggingFaceTokenizer.newInstance(tokenizerFile,
				Map.of("truncation", "true", "maxLength", "256"));
		this.session = environment.createSession(modelFile.toString(), new OrtSession.SessionOptions());
	}

	/** One pair at a time: in a batch, the compressed model would give a text a score that depends on its neighbours. */
	double score(String question, String text) {
		Encoding encoding = tokenizer.encode(question, text);
		Map<String, OnnxTensor> inputs = new HashMap<>();
		try {
			inputs.put("input_ids", tensor(encoding.getIds()));
			inputs.put("attention_mask", tensor(encoding.getAttentionMask()));
			if (session.getInputNames().contains("token_type_ids")) {
				inputs.put("token_type_ids", tensor(encoding.getTypeIds()));
			}
			try (OrtSession.Result result = session.run(inputs)) {
				float[][] value = (float[][]) result.get(0).getValue();
				return 1 / (1 + Math.exp(-value[0][0]));
			}
		}
		catch (OrtException e) {
			throw new IllegalStateException("Reranking failed", e);
		}
		finally {
			inputs.values().forEach(OnnxTensor::close);
		}
	}

	private OnnxTensor tensor(long[] values) throws OrtException {
		return OnnxTensor.createTensor(environment, new long[][] { values });
	}

	@Override
	public void close() throws OrtException {
		session.close();
		tokenizer.close();
	}

}
