import SwiftUI

struct SkeletonCardView: View {
    var edgeToEdge: Bool = true
    @State private var dimmed: Bool = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            RoundedRectangle(cornerRadius: edgeToEdge ? 0 : 14, style: .continuous)
                .fill(Color.secondary.opacity(dimmed ? 0.12 : 0.24))
                .aspectRatio(16.0 / 9.0, contentMode: .fill)

            HStack(alignment: .top, spacing: 11) {
                Circle()
                    .fill(Color.secondary.opacity(dimmed ? 0.12 : 0.24))
                    .frame(width: 36, height: 36)

                VStack(alignment: .leading, spacing: 7) {
                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                        .fill(Color.secondary.opacity(dimmed ? 0.12 : 0.24))
                        .frame(height: 14)
                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                        .fill(Color.secondary.opacity(dimmed ? 0.10 : 0.20))
                        .frame(width: 180, height: 11)
                }
                Spacer(minLength: 16)
            }
            .padding(.horizontal, edgeToEdge ? 14 : 0)
        }
        .onAppear {
            withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) {
                dimmed = true
            }
        }
        .onDisappear {
            dimmed = false
        }
        .accessibilityHidden(true)
    }
}
