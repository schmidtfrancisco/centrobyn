package ar.org.centroblancoynegro.gestion.disciplines;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Íconos que puede llevar una disciplina, con la clave {@code familia:nombre}.
 * Es una lista cerrada: la pantalla tiene la misma, agrupada por deporte, en
 * {@code discipline-icons.ts}.
 */
final class DisciplineIcons {

    private static final String LUCIDE = """
            football goal basketball volleyball ball-wave tennis-ball table-tennis hockey-stick ice-hockey
            rugby-ball football-helmet baseball bowling golf-ball person-swimming waves waves-ladder ice-skate
            person-running footprints sport-shoe bike person-cycling dumbbell biceps-flexed weight boxing-glove
            hand-fist sword swords chess-knight chess-king chess-rook chess-queen kayak sailboat mountain tent
            target trophy medal whistle shirt activity
            """;

    private static final String TABLER = """
            ball-football play-football ball-basketball play-basketball ball-volleyball play-volleyball
            play-handball ball-tennis ping-pong rugby ball-american-football ball-baseball cricket ball-bowling
            bowling curling golf disc-golf swimming roller-skating ice-skating skateboarding run run-sprint
            jump-rope bike gymnastics yoga stretching stretching-2 exercise-ball barbell dumbbell weight treadmill
            karate chess chess-knight chess-king chess-queen chess-rook chess-bishop horse kayak sailboat mountain
            trekking target bow trophy medal medal-2 olympic-torch shirt-sport stopwatch
            """;

    static final Set<String> KEYS = Stream.concat(keys("lucide", LUCIDE), keys("tabler", TABLER))
            .collect(Collectors.toUnmodifiableSet());

    private DisciplineIcons() {
    }

    private static Stream<String> keys(String family, String names) {
        return Stream.of(names.strip().split("\\s+")).map(name -> family + ":" + name);
    }
}
