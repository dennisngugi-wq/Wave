package ddd.wave.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ddd.wave.service.SheetGrid;

/** Shows a chosen upload file as a table, and hands it back with the corrections. Nothing is stored. */
@RestController
public class UploadPreviewController {

	@PostMapping("/upload-preview")
	public ResponseEntity<?> preview(@RequestParam MultipartFile file) {
		try {
			return ResponseEntity.ok(Map.of("tabs", SheetGrid.tabs(file.getBytes())));
		} catch (IOException | RuntimeException e) {
			return ResponseEntity.badRequest().body(Map.of("error", "This file could not be read as Excel."));
		}
	}

	@PostMapping("/upload-preview/apply")
	public ResponseEntity<byte[]> apply(@RequestParam MultipartFile file, @RequestParam String changes) throws IOException {
		return ResponseEntity.ok().header("Content-Type", "application/octet-stream").body(SheetGrid.edited(file.getBytes(), changes));
	}
}
