import AppIntents
import SwiftUI
import WidgetKit

@available(iOS 18.0, *)
struct NewTaskControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "bot.seira.app.new-task-control") {
            ControlWidgetButton(action: OpenURLIntent(WidgetLinks.newTask)) {
                Label("New task", systemImage: "plus")
            }
        }
        .displayName("New task")
    }
}
