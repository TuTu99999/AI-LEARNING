import { useMemo } from "react";
import { createBackendClient } from "./http";
export default function useAxiosWithoutLoader() {
  return useMemo(() => createBackendClient(), []);
}
