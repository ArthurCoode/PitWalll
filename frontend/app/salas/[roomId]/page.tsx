import { Suspense } from "react";

import { RoomView } from "@/components/pitwall/room-view";

export default function RoomPage({ params }: PageProps<"/salas/[roomId]">) {
  return (
    <Suspense fallback={<div className="flex-1 animate-pulse bg-background" aria-busy="true" />}>
      <RoomView params={params} />
    </Suspense>
  );
}
