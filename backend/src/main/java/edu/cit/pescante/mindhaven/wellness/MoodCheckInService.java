package edu.cit.pescante.mindhaven.wellness;

import edu.cit.pescante.mindhaven.common.ApiException;
import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import edu.cit.pescante.mindhaven.user.PseudonymGenerator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class MoodCheckInService {

    public static final Set<String> VALID_MOODS = Set.of(
            "CALM", "HOPEFUL", "STRESSED", "ANXIOUS", "OVERWHELMED", "NEED_SUPPORT"
    );

    private final MoodCheckInRepository moodCheckInRepository;
    private final PseudonymGenerator pseudonymGenerator;

    public MoodCheckInService(
            MoodCheckInRepository moodCheckInRepository,
            PseudonymGenerator pseudonymGenerator
    ) {
        this.moodCheckInRepository = moodCheckInRepository;
        this.pseudonymGenerator = pseudonymGenerator;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> listMyMoodCheckIns(AuthenticatedUser currentUser, int page, int size) {
        Page<MoodCheckIn> checkInPage = moodCheckInRepository
                .findByStudentPseudonymIdOrderByCreatedAtDesc(currentUser.id(), PageRequest.of(page, size));

        List<Map<String, Object>> items = checkInPage.getContent().stream()
                .map(this::toView)
                .toList();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("items", items);
        response.put("page", checkInPage.getNumber());
        response.put("size", checkInPage.getSize());
        response.put("totalElements", checkInPage.getTotalElements());
        response.put("totalPages", checkInPage.getTotalPages());
        response.put("hasNext", checkInPage.hasNext());
        response.put("hasPrevious", checkInPage.hasPrevious());
        return response;
    }

    @Transactional
    public Map<String, Object> recordMoodCheckIn(AuthenticatedUser currentUser, CreateMoodCheckInRequest request) {
        String moodCode = request.moodCode().trim().toUpperCase(Locale.ROOT);
        if (!VALID_MOODS.contains(moodCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid mood selection.");
        }

        String note = request.note() == null ? "" : request.note().trim();
        if (!note.isEmpty()) {
            String piiErr = pseudonymGenerator.validateBio(note);
            if (piiErr != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Reflection note cannot contain emails or long numeric IDs.");
            }
        }

        MoodCheckIn entity = new MoodCheckIn();
        entity.setStudentPseudonymId(currentUser.id());
        entity.setMoodCode(moodCode);
        entity.setIntensity(request.intensity());
        entity.setNote(note.isEmpty() ? null : note);
        entity = moodCheckInRepository.save(entity);

        boolean recommendToolkit = "OVERWHELMED".equals(moodCode) || "NEED_SUPPORT".equals(moodCode) || request.intensity() >= 4;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("checkIn", toView(entity));
        result.put("recommendToolkit", recommendToolkit);
        result.put("recommendation", recommendToolkit
                ? "Consider taking 60 seconds with the Box Breathing exercise in Calm Toolkit or joining a peer support room."
                : "Thank you for checking in with yourself today.");
        return result;
    }

    private Map<String, Object> toView(MoodCheckIn c) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("checkinId", c.getCheckinId());
        map.put("moodCode", c.getMoodCode());
        map.put("intensity", c.getIntensity());
        map.put("note", c.getNote());
        map.put("createdAt", c.getCreatedAt());
        return map;
    }
}
