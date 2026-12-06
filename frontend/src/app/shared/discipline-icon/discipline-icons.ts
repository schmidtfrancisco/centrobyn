import {
  LucideActivity,
  LucideBallWave,
  LucideBaseball,
  LucideBasketball,
  LucideBicepsFlexed,
  LucideBike,
  LucideBowling,
  LucideBoxingGlove,
  LucideChessKing,
  LucideChessKnight,
  LucideChessQueen,
  LucideChessRook,
  LucideDumbbell,
  LucideFootball,
  LucideFootballHelmet,
  LucideFootprints,
  LucideGoal,
  LucideGolfBall,
  LucideHandFist,
  LucideHockeyStick,
  LucideIceHockey,
  LucideIceSkate,
  LucideKayak,
  LucideMedal,
  LucideMountain,
  LucidePersonCycling,
  LucidePersonRunning,
  LucidePersonSwimming,
  LucideRugbyBall,
  LucideSailboat,
  LucideShirt,
  LucideSportShoe,
  LucideSword,
  LucideSwords,
  LucideTableTennis,
  LucideTarget,
  LucideTennisBall,
  LucideTent,
  LucideTrophy,
  LucideVolleyball,
  LucideWaves,
  LucideWavesLadder,
  LucideWeight,
  LucideWhistle,
  type LucideIcon,
} from '@lucide/angular';
import {
  IconBallAmericanFootball,
  IconBallBaseball,
  IconBallBasketball,
  IconBallBowling,
  IconBallFootball,
  IconBallTennis,
  IconBallVolleyball,
  IconBarbell,
  IconBike,
  IconBow,
  IconBowling,
  IconChess,
  IconChessBishop,
  IconChessKing,
  IconChessKnight,
  IconChessQueen,
  IconChessRook,
  IconCricket,
  IconCurling,
  IconDiscGolf,
  IconDumbbell,
  IconExerciseBall,
  IconGolf,
  IconGymnastics,
  IconHorse,
  IconIceSkating,
  IconJumpRope,
  IconKarate,
  IconKayak,
  IconMedal,
  IconMedal2,
  IconMountain,
  IconOlympicTorch,
  IconPingPong,
  IconPlayBasketball,
  IconPlayFootball,
  IconPlayHandball,
  IconPlayVolleyball,
  IconRollerSkating,
  IconRugby,
  IconRun,
  IconRunSprint,
  IconSailboat,
  IconShirtSport,
  IconSkateboarding,
  IconStopwatch,
  IconStretching,
  IconStretching2,
  IconSwimming,
  IconTarget,
  IconTreadmill,
  IconTrekking,
  IconTrophy,
  IconWeight,
  IconYoga,
} from '@tabler/icons-angular';

/** Un ícono de disciplina: su clave (`familia:nombre`, la que guarda la base) y su dibujo. */
export type DisciplineIconOption =
  { key: string; lucide: LucideIcon } | { key: string; tabler: typeof IconTrophy };

export interface DisciplineIconGroup {
  sport: string;
  icons: DisciplineIconOption[];
}

/**
 * Lista cerrada de íconos de disciplina, agrupados por deporte. El servidor
 * valida contra la misma lista (`DisciplineIcons.java`).
 */
export const DISCIPLINE_ICON_GROUPS: DisciplineIconGroup[] = [
  {
    sport: 'Fútbol',
    icons: [
      { key: 'lucide:football', lucide: LucideFootball },
      { key: 'lucide:goal', lucide: LucideGoal },
      { key: 'tabler:ball-football', tabler: IconBallFootball },
      { key: 'tabler:play-football', tabler: IconPlayFootball },
    ],
  },
  {
    sport: 'Básquet',
    icons: [
      { key: 'lucide:basketball', lucide: LucideBasketball },
      { key: 'tabler:ball-basketball', tabler: IconBallBasketball },
      { key: 'tabler:play-basketball', tabler: IconPlayBasketball },
    ],
  },
  {
    sport: 'Vóley',
    icons: [
      { key: 'lucide:volleyball', lucide: LucideVolleyball },
      { key: 'lucide:ball-wave', lucide: LucideBallWave },
      { key: 'tabler:ball-volleyball', tabler: IconBallVolleyball },
      { key: 'tabler:play-volleyball', tabler: IconPlayVolleyball },
    ],
  },
  {
    sport: 'Handball',
    icons: [{ key: 'tabler:play-handball', tabler: IconPlayHandball }],
  },
  {
    sport: 'Tenis y pádel',
    icons: [
      { key: 'lucide:tennis-ball', lucide: LucideTennisBall },
      { key: 'tabler:ball-tennis', tabler: IconBallTennis },
    ],
  },
  {
    sport: 'Tenis de mesa',
    icons: [
      { key: 'lucide:table-tennis', lucide: LucideTableTennis },
      { key: 'tabler:ping-pong', tabler: IconPingPong },
    ],
  },
  {
    sport: 'Hockey',
    icons: [
      { key: 'lucide:hockey-stick', lucide: LucideHockeyStick },
      { key: 'lucide:ice-hockey', lucide: LucideIceHockey },
    ],
  },
  {
    sport: 'Rugby',
    icons: [
      { key: 'lucide:rugby-ball', lucide: LucideRugbyBall },
      { key: 'tabler:rugby', tabler: IconRugby },
    ],
  },
  {
    sport: 'Fútbol americano',
    icons: [
      { key: 'lucide:football-helmet', lucide: LucideFootballHelmet },
      { key: 'tabler:ball-american-football', tabler: IconBallAmericanFootball },
    ],
  },
  {
    sport: 'Béisbol, sóftbol y cricket',
    icons: [
      { key: 'lucide:baseball', lucide: LucideBaseball },
      { key: 'tabler:ball-baseball', tabler: IconBallBaseball },
      { key: 'tabler:cricket', tabler: IconCricket },
    ],
  },
  {
    sport: 'Bochas y bowling',
    icons: [
      { key: 'lucide:bowling', lucide: LucideBowling },
      { key: 'tabler:ball-bowling', tabler: IconBallBowling },
      { key: 'tabler:bowling', tabler: IconBowling },
      { key: 'tabler:curling', tabler: IconCurling },
    ],
  },
  {
    sport: 'Golf',
    icons: [
      { key: 'lucide:golf-ball', lucide: LucideGolfBall },
      { key: 'tabler:golf', tabler: IconGolf },
      { key: 'tabler:disc-golf', tabler: IconDiscGolf },
    ],
  },
  {
    sport: 'Natación',
    icons: [
      { key: 'lucide:person-swimming', lucide: LucidePersonSwimming },
      { key: 'lucide:waves', lucide: LucideWaves },
      { key: 'lucide:waves-ladder', lucide: LucideWavesLadder },
      { key: 'tabler:swimming', tabler: IconSwimming },
    ],
  },
  {
    sport: 'Patín y skate',
    icons: [
      { key: 'lucide:ice-skate', lucide: LucideIceSkate },
      { key: 'tabler:roller-skating', tabler: IconRollerSkating },
      { key: 'tabler:ice-skating', tabler: IconIceSkating },
      { key: 'tabler:skateboarding', tabler: IconSkateboarding },
    ],
  },
  {
    sport: 'Atletismo',
    icons: [
      { key: 'lucide:person-running', lucide: LucidePersonRunning },
      { key: 'lucide:footprints', lucide: LucideFootprints },
      { key: 'lucide:sport-shoe', lucide: LucideSportShoe },
      { key: 'tabler:run', tabler: IconRun },
      { key: 'tabler:run-sprint', tabler: IconRunSprint },
      { key: 'tabler:jump-rope', tabler: IconJumpRope },
    ],
  },
  {
    sport: 'Ciclismo',
    icons: [
      { key: 'lucide:bike', lucide: LucideBike },
      { key: 'lucide:person-cycling', lucide: LucidePersonCycling },
      { key: 'tabler:bike', tabler: IconBike },
    ],
  },
  {
    sport: 'Gimnasia y yoga',
    icons: [
      { key: 'tabler:gymnastics', tabler: IconGymnastics },
      { key: 'tabler:yoga', tabler: IconYoga },
      { key: 'tabler:stretching', tabler: IconStretching },
      { key: 'tabler:stretching-2', tabler: IconStretching2 },
      { key: 'tabler:exercise-ball', tabler: IconExerciseBall },
    ],
  },
  {
    sport: 'Musculación',
    icons: [
      { key: 'lucide:dumbbell', lucide: LucideDumbbell },
      { key: 'lucide:biceps-flexed', lucide: LucideBicepsFlexed },
      { key: 'lucide:weight', lucide: LucideWeight },
      { key: 'tabler:barbell', tabler: IconBarbell },
      { key: 'tabler:dumbbell', tabler: IconDumbbell },
      { key: 'tabler:weight', tabler: IconWeight },
      { key: 'tabler:treadmill', tabler: IconTreadmill },
    ],
  },
  {
    sport: 'Deportes de combate',
    icons: [
      { key: 'lucide:boxing-glove', lucide: LucideBoxingGlove },
      { key: 'lucide:hand-fist', lucide: LucideHandFist },
      { key: 'tabler:karate', tabler: IconKarate },
    ],
  },
  {
    sport: 'Esgrima',
    icons: [
      { key: 'lucide:sword', lucide: LucideSword },
      { key: 'lucide:swords', lucide: LucideSwords },
    ],
  },
  {
    sport: 'Ajedrez',
    icons: [
      { key: 'lucide:chess-knight', lucide: LucideChessKnight },
      { key: 'lucide:chess-king', lucide: LucideChessKing },
      { key: 'lucide:chess-rook', lucide: LucideChessRook },
      { key: 'lucide:chess-queen', lucide: LucideChessQueen },
      { key: 'tabler:chess', tabler: IconChess },
      { key: 'tabler:chess-knight', tabler: IconChessKnight },
      { key: 'tabler:chess-king', tabler: IconChessKing },
      { key: 'tabler:chess-queen', tabler: IconChessQueen },
      { key: 'tabler:chess-rook', tabler: IconChessRook },
      { key: 'tabler:chess-bishop', tabler: IconChessBishop },
    ],
  },
  {
    sport: 'Equitación',
    icons: [{ key: 'tabler:horse', tabler: IconHorse }],
  },
  {
    sport: 'Náutica',
    icons: [
      { key: 'lucide:kayak', lucide: LucideKayak },
      { key: 'lucide:sailboat', lucide: LucideSailboat },
      { key: 'tabler:kayak', tabler: IconKayak },
      { key: 'tabler:sailboat', tabler: IconSailboat },
    ],
  },
  {
    sport: 'Montaña',
    icons: [
      { key: 'lucide:mountain', lucide: LucideMountain },
      { key: 'lucide:tent', lucide: LucideTent },
      { key: 'tabler:mountain', tabler: IconMountain },
      { key: 'tabler:trekking', tabler: IconTrekking },
    ],
  },
  {
    sport: 'Tiro y arquería',
    icons: [
      { key: 'lucide:target', lucide: LucideTarget },
      { key: 'tabler:target', tabler: IconTarget },
      { key: 'tabler:bow', tabler: IconBow },
    ],
  },
  {
    sport: 'Otros',
    icons: [
      { key: 'lucide:trophy', lucide: LucideTrophy },
      { key: 'lucide:medal', lucide: LucideMedal },
      { key: 'lucide:whistle', lucide: LucideWhistle },
      { key: 'lucide:shirt', lucide: LucideShirt },
      { key: 'lucide:activity', lucide: LucideActivity },
      { key: 'tabler:trophy', tabler: IconTrophy },
      { key: 'tabler:medal', tabler: IconMedal },
      { key: 'tabler:medal-2', tabler: IconMedal2 },
      { key: 'tabler:olympic-torch', tabler: IconOlympicTorch },
      { key: 'tabler:shirt-sport', tabler: IconShirtSport },
      { key: 'tabler:stopwatch', tabler: IconStopwatch },
    ],
  },
];

/** Los mismos íconos, por clave. */
export const DISCIPLINE_ICONS: ReadonlyMap<string, DisciplineIconOption> = new Map(
  DISCIPLINE_ICON_GROUPS.flatMap((group) => group.icons).map((icon) => [icon.key, icon]),
);
