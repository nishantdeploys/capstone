package io.skillverge.scenario.engine;

import io.skillverge.scenario.dto.ChallengeDefinitionDto;
import io.skillverge.scenario.dto.ExecuteScenarioRequest;
import io.skillverge.scenario.dto.ExecuteScenarioResponse;
import io.skillverge.scenario.model.ScenarioSession;

import java.util.List;
import java.util.Map;

public interface ScenarioHandler {

    String family();

    List<ChallengeDefinitionDto> definitions();

    Map<String, Object> initialState(String variant, long seed);

    ExecuteScenarioResponse handle(ScenarioSession session, Map<String, Object> state, ExecuteScenarioRequest req);
}
