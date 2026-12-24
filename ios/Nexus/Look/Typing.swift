import SwiftUI

extension View {
    /// La hauteur que le clavier prend en bas de l'écran.
    func readsKeyboard(_ height: Binding<CGFloat>) -> some View { modifier(KeyboardHeight(height: height)) }

    /// Pour une ligne de commande : iOS ne change ni les guillemets ni les tirets tapés.
    func plainTyping() -> some View {
        onReceive(NotificationCenter.default.publisher(for: UITextField.textDidBeginEditingNotification)) { note in
            guard let field = note.object as? UITextField, field.smartQuotesType != .no else { return }
            field.smartQuotesType = .no
            field.smartDashesType = .no
            field.reloadInputViews()
        }
    }
}

private struct KeyboardHeight: ViewModifier {
    @Binding var height: CGFloat
    @Environment(\.layout) private var layout

    func body(content: Content) -> some View {
        content.onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
            guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
            withAnimation(calm ? nil : .easeOut(duration: 0.25)) { height = max(0, layout.size.height - frame.minY) }
        }
    }
}
