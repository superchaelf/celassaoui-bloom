package fr.portfolio.bloom.search;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * Turns a text into 384 numbers with multilingual-e5-small, running locally.
 * Texts with a close meaning get close vectors, even across languages (a French question finds English news).
 *
 * <p>E5 models expect a prefix: "query:" for a question, "passage:" for a document.
 */
class E5EmbeddingModel extends AbstractEmbeddingModel implements AutoCloseable {

	static final int DIMENSIONS = 384;

	private final OrtEnvironment environment = OrtEnvironment.getEnvironment();

	private final HuggingFaceTokenizer tokenizer;

	private final OrtSession session;

	E5EmbeddingModel(Path tokenizerFile, Path modelFile) throws IOException, OrtException {
		this.tokenizer = HuggingFaceTokenizer.newInstance(tokenizerFile,
				Map.of("truncation", "true", "maxLength", "512"));
		this.session = environment.createSession(modelFile.toString(), new OrtSession.SessionOptions());
	}

	@Override
	public float[] embed(String question) {
		return vectorize("query: " + question);
	}

	@Override
	public float[] embed(Document document) {
		return vectorize(getEmbeddingContent(document));
	}

	/** Used by PgVectorStore when documents are added. */
	@Override
	public String getEmbeddingContent(Document document) {
		return "passage: " + document.getText();
	}

	@Override
	public EmbeddingResponse call(EmbeddingRequest request) {
		List<Embedding> results = new ArrayList<>();
		for (String text : request.getInstructions()) {
			results.add(new Embedding(vectorize(text), results.size()));
		}
		return new EmbeddingResponse(results);
	}

	@Override
	public int dimensions() {
		return DIMENSIONS;
	}

	private float[] vectorize(String text) {
		// 1. The tokenizer splits the text into word pieces, identified by numbers.
		Encoding encoding = tokenizer.encode(text);
		Map<String, OnnxTensor> inputs = new HashMap<>();
		try {
			inputs.put("input_ids", tensor(encoding.getIds()));
			inputs.put("attention_mask", tensor(encoding.getAttentionMask()));
			if (session.getInputNames().contains("token_type_ids")) {
				inputs.put("token_type_ids", tensor(encoding.getTypeIds()));
			}
			// 2. The model produces one vector per token.
			try (OrtSession.Result result = session.run(inputs)) {
				float[][][] perToken = (float[][][]) result.get("last_hidden_state").orElseThrow().getValue();
				// 3. Their average is a single vector for the whole text.
				return normalizedMean(perToken[0]);
			}
		}
		catch (OrtException e) {
			throw new IllegalStateException("Embedding computation failed", e);
		}
		finally {
			inputs.values().forEach(OnnxTensor::close);
		}
	}

	private OnnxTensor tensor(long[] values) throws OrtException {
		return OnnxTensor.createTensor(environment, new long[][] { values });
	}

	static float[] normalizedMean(float[][] vectors) {
		float[] sum = new float[vectors[0].length];
		for (float[] vector : vectors) {
			for (int i = 0; i < sum.length; i++) {
				sum[i] += vector[i];
			}
		}
		double norm = 0;
		for (float v : sum) {
			norm += v * v;
		}
		norm = Math.sqrt(norm);
		for (int i = 0; i < sum.length; i++) {
			sum[i] /= (float) norm;
		}
		return sum;
	}

	@Override
	public void close() throws OrtException {
		session.close();
		tokenizer.close();
	}

}
