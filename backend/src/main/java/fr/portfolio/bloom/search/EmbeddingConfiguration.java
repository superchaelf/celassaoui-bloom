package fr.portfolio.bloom.search;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import ai.onnxruntime.OrtException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class EmbeddingConfiguration {

	private static final Logger log = LoggerFactory.getLogger(EmbeddingConfiguration.class);

	/** Local model: free, and nothing leaves the machine to be indexed. */
	@Bean
	E5EmbeddingModel embeddingModel(@Value("${bloom.embedding.base-url}") String baseUrl,
			@Value("${bloom.embedding.cache}") Path cache) throws IOException, OrtException {
		return new E5EmbeddingModel(download(baseUrl + "/tokenizer.json", cache.resolve("tokenizer.json")),
				download(baseUrl + "/onnx/model_quantized.onnx", cache.resolve("model_quantized.onnx")));
	}

	/** Also local. Its files have their own folder: both models come with a "tokenizer.json". */
	@Bean
	Reranker reranker(@Value("${bloom.reranker.base-url}") String baseUrl,
			@Value("${bloom.embedding.cache}") Path cache) throws IOException, OrtException {
		Path folder = cache.resolve("reranker");
		return new Reranker(download(baseUrl + "/tokenizer.json", folder.resolve("tokenizer.json")),
				download(baseUrl + "/onnx/model_quint8_avx2.onnx", folder.resolve("model_quint8_avx2.onnx")));
	}

	/** Downloads once. The temporary file avoids keeping a truncated model. */
	private static Path download(String url, Path cible) throws IOException {
		if (Files.exists(cible)) {
			return cible;
		}
		log.info("First start: downloading {}", url);
		Files.createDirectories(cible.getParent());
		Path temporaire = Files.createTempFile(cible.getParent(), "download", ".tmp");
		try (InputStream stream = URI.create(url).toURL().openStream()) {
			Files.copy(stream, temporaire, StandardCopyOption.REPLACE_EXISTING);
			return Files.move(temporaire, cible, StandardCopyOption.REPLACE_EXISTING);
		}
		finally {
			Files.deleteIfExists(temporaire);
		}
	}

}
