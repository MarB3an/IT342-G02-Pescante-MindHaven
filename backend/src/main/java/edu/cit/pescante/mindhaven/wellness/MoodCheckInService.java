package edu.cit.pescante.mindhaven.wellness;

import edu.cit.pescante.mindhaven.common.ApiException;
import edu.cit.pescante.mindhaven.security.AuthenticatedUser;
import edu.cit.pescante.mindhaven.user.PseudonymGenerator;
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
    public List<Map<String, Object>> listMyMoodCheckIns(AuthenticatedUser currentUser) {
        return moodCheckInRepository.findTop20ByStudentPseudonymIdOrderByCreatedAtDesc(currentUser.id())
                .stream()
                .map(this::toView)
                .toList();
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
