package io.liftlog.core;

import java.util.List;
import java.util.Locale;

public interface ExerciseCatalog {
    record Entry(String muscle,String name,List<String> aliases) {}
    List<Entry> entries();
    default List<Entry> search(String query) {
        String q=query.toLowerCase(Locale.ROOT).trim();
        return entries().stream().filter(e->e.name().toLowerCase(Locale.ROOT).contains(q)||e.muscle().toLowerCase(Locale.ROOT).contains(q)||e.aliases().stream().anyMatch(a->a.contains(q))).collect(java.util.stream.Collectors.toList());
    }
    static ExerciseCatalog standard() {
        return ()->java.util.Arrays.asList(
            new Entry("Chest","Bench Press",java.util.Arrays.asList("bench press","flat bench","barbell bench")),
            new Entry("Chest","Dumbbell Press",java.util.Arrays.asList("dumbbell press","flat dumbbell press","flat db press","db press","dumbbell bench press","flat dumbbell bench press")),
            new Entry("Chest","Incline Dumbbell Press",java.util.Arrays.asList("incline dumbbell press","incline db press","incline dumbbell bench press","incline press")),
            new Entry("Chest","Cable Fly",java.util.Arrays.asList("cable fly","cable crossover","chest fly")),
            new Entry("Chest","Push-up",java.util.Arrays.asList("push up","push ups","pushup")),
            new Entry("Back","Lat Pulldown",java.util.Arrays.asList("lat pulldown","lat pull down")),
            new Entry("Back","Seated Row",java.util.Arrays.asList("seated row","seated rowing","cable row")),
            new Entry("Back","Pull-up",java.util.Arrays.asList("pull ups","pull up","pullup")),
            new Entry("Back","Dumbbell Row",java.util.Arrays.asList("dumbbell row","db row","incline bench db rowing")),
            new Entry("Back","Straight Arm Pulldown",java.util.Arrays.asList("straight arm pulldown","straight arm row")),
            new Entry("Back","Deadlift",java.util.Arrays.asList("deadlift","dead lift")),
            new Entry("Legs","Squat",java.util.Arrays.asList("squat","back squat","barbell squat")),
            new Entry("Legs","Leg Press",java.util.Arrays.asList("leg press")),
            new Entry("Legs","Leg Curl",java.util.Arrays.asList("leg curl","hamstring curl")),
            new Entry("Legs","Leg Extension",java.util.Arrays.asList("leg extension")),
            new Entry("Legs","Romanian Deadlift",java.util.Arrays.asList("romanian deadlift","rdl")),
            new Entry("Legs","Calf Raise",java.util.Arrays.asList("calf raise","calf raises")),
            new Entry("Shoulders","Overhead Press",java.util.Arrays.asList("overhead press","ohp","shoulder press","dumbbell shoulder press","dumbbell overhead press")),
            new Entry("Shoulders","Lateral Raise",java.util.Arrays.asList("lateral raise","side raise")),
            new Entry("Shoulders","Rear Delt Fly",java.util.Arrays.asList("rear delt fly","reverse fly")),
            new Entry("Biceps","Dumbbell Curl",java.util.Arrays.asList("dumbbell curl","bicep curl","biceps curl")),
            new Entry("Biceps","Hammer Curl",java.util.Arrays.asList("hammer curl")),
            new Entry("Triceps","Cable Pushdown",java.util.Arrays.asList("cable pushdown","tricep pushdown","rope pushdown")),
            new Entry("Triceps","Overhead Triceps Extension",java.util.Arrays.asList("overhead triceps extension","tricep extension")),
            new Entry("Core","Crunch",java.util.Arrays.asList("crunch","crunches")),
            new Entry("Core","Hanging Leg Raise",java.util.Arrays.asList("hanging leg raise","leg raise"))
        );
    }
}
