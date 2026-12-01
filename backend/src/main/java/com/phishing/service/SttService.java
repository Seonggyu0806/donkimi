package com.phishing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.beans.factory.annotation.Value;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class SttService {

    @Value("${naver.stt.client.id}")
    private String CLIENT_ID;
    @Value("${naver.stt.client.secret}")
    private String CLIENT_SECRET;

    // 네이버 STT는 유료라 하루 호출(조각) 상한을 둔다 (Render 환경변수 NAVER_STT_DAILY_LIMIT로 변경)
    @Value("${naver.stt.daily-limit}")
    private int dailyLimit;

    private final ApiUsageLimiter apiUsageLimiter;

    private static final int CHUNK_SECONDS = 50; // 네이버 STT 제한 60초보다 여유있게 50초
    private static final int FFMPEG_TIMEOUT_SECONDS = 60; // 변환이 멈추면 요청이 끝없이 걸려 있지 않게

    // 외부에서 호출하는 메인 메서드 - 자동 분할 후 STT 변환
    public String transcribeAudio(MultipartFile file) {
        Path tempDir = null;
        try {
            // 1. 임시 디렉토리에 업로드 파일 저장
            tempDir = Files.createTempDirectory("stt_");
            String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "audio.mp3";
            String ext = originalName.contains(".") ? originalName.substring(originalName.lastIndexOf(".")) : ".mp3";
            Path inputPath = tempDir.resolve("input" + ext);
            file.transferTo(inputPath.toFile());

            // 2. FFmpeg로 50초 단위 분할
            List<File> chunks = splitAudio(inputPath.toFile(), tempDir);

            // 3. 각 조각 STT 변환 후 합치기 (말소리가 없으면 빈 문자열 → 호출한 쪽에서 AI로 보내지 않음)
            StringBuilder result = new StringBuilder();
            for (File chunk : chunks) {
                String text = callNaverStt(Files.readAllBytes(chunk.toPath()));
                if (!text.isBlank()) {
                    if (result.length() > 0) result.append("\n"); // 50초 조각마다 줄을 나눠 읽기 쉽게
                    result.append(text.trim());
                }
            }
            return result.toString();

        } catch (ApiUsageLimiter.DailyLimitExceededException | ExternalApiException e) {
            throw e;    // 하루 상한(429)·외부 API 실패(503)는 삼키지 않고 위로 올림
        } catch (Exception e) {
            // 파일 저장·FFmpeg 분할 실패 등
            throw new ExternalApiException("음성 변환 중 문제가 생겼어요. 잠시 후 다시 시도해 주세요.", e);
        } finally {
            // 5. 임시 파일 정리
            if (tempDir != null) deleteTempDir(tempDir.toFile());
        }
    }

    // FFmpeg로 오디오를 16kHz 모노 wav로 바꾸면서 CHUNK_SECONDS 단위로 분할
    // (예전 "-c copy"는 원본 형식 그대로 잘라서 m4a 등은 조각이 깨지거나 첫 조각에만 헤더가 붙었음.
    //  16kHz 모노는 전화 음성 인식에 맞는 형식이고, 50초 조각이 약 1.6MB라 네이버 제한 안에 듦)
    private List<File> splitAudio(File input, Path tempDir) throws Exception {
        String outputPattern = tempDir.resolve("chunk_%03d.wav").toString();

        ProcessBuilder pb = new ProcessBuilder(
                "ffmpeg", "-hide_banner", "-loglevel", "error",
                "-i", input.getAbsolutePath(),
                "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le",
                "-f", "segment",
                "-segment_time", String.valueOf(CHUNK_SECONDS),
                "-y",
                outputPattern
        );
        pb.redirectErrorStream(true);
        // FFmpeg 출력을 읽지 않으면 출력 버퍼가 차서 FFmpeg가 멈출 수 있어 버린다
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process = pb.start();
        if (!process.waitFor(FFMPEG_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("FFmpeg 변환 시간 초과");
        }

        // 생성된 chunk 파일들을 이름순으로 정렬해서 반환
        File[] chunks = tempDir.toFile().listFiles(f -> f.getName().startsWith("chunk_"));
        if (chunks == null || chunks.length == 0) {
            // FFmpeg 분할 실패 시 원본 파일 그대로 사용
            return List.of(input);
        }
        Arrays.sort(chunks, Comparator.comparing(File::getName));
        return new ArrayList<>(Arrays.asList(chunks));
    }

    // 네이버 STT API 호출
    private String callNaverStt(byte[] audioBytes) {
        // 조각마다 1회로 센다. 상한을 넘으면 네이버를 부르지 않음 (try 밖에서 검사해 예외가 삼켜지지 않게)
        apiUsageLimiter.acquire("NAVER_STT", dailyLimit);
        try {
            String apiUrl = "https://naveropenapi.apigw.ntruss.com/recog/v1/stt?lang=Kor";

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
            headers.set("X-NCP-APIGW-API-KEY-ID", CLIENT_ID);
            headers.set("X-NCP-APIGW-API-KEY", CLIENT_SECRET);

            HttpEntity<byte[]> requestEntity = new HttpEntity<>(audioBytes, headers);
            RestTemplate restTemplate = new RestTemplate();
            ResponseEntity<Map> response = restTemplate.postForEntity(apiUrl, requestEntity, Map.class);

            Object text = response.getBody() != null ? response.getBody().get("text") : null;
            return text != null ? text.toString() : "";

        } catch (org.springframework.web.client.HttpClientErrorException e) {
            if (e.getStatusCode().value() == 413) {
                return ""; // 분할했는데도 크면 해당 조각은 스킵
            }
            throw new ExternalApiException("음성 인식 서비스에 잠시 문제가 있어요. 잠시 후 다시 시도해 주세요.", e);
        } catch (Exception e) {
            // 조용히 ""를 돌려주면 '말소리 없음'과 구분되지 않아 예외로 올림
            throw new ExternalApiException("음성 인식 서비스에 잠시 문제가 있어요. 잠시 후 다시 시도해 주세요.", e);
        }
    }

    // 임시 디렉토리 전체 삭제
    private void deleteTempDir(File dir) {
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        dir.delete();
    }
}
